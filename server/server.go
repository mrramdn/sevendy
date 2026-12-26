package main

import (
	"context"
	"crypto/rand"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"log"
	"math"
	"net/http"
	"net/netip"
	"os"
	"regexp"
	"slices"
	"strconv"
	"strings"
	"sync"
	"time"
	"unicode/utf8"

	"github.com/anthropics/anthropic-sdk-go/v2"
)

const (
	maxBody       = 6 << 20
	maxText       = 6_000
	maxPerMinute  = 10
	uploadTimeout = 60 * time.Second
	// A picture of a whole timetable is a long answer.
	claudeTimeout = 110 * time.Second
)

type server struct {
	reader     *reader // nil when no key is set
	usage      *usage
	minute     minuteLimit
	trustProxy bool
	timeout    time.Duration
	now        func() time.Time
}

func newServer(claude *reader, counts *usage, trustProxy bool) *server {
	return &server{
		reader:     claude,
		usage:      counts,
		minute:     minuteLimit{calls: map[string][]time.Time{}},
		trustProxy: trustProxy,
		timeout:    claudeTimeout,
		now:        time.Now,
	}
}

func (s *server) handler() http.Handler {
	mux := http.NewServeMux()
	mux.HandleFunc("GET /health", func(w http.ResponseWriter, _ *http.Request) {
		writeJSON(w, http.StatusOK, map[string]string{"status": "ok"})
	})
	mux.HandleFunc("POST /v1/read", s.handleRead)
	return mux
}

type readRequest struct {
	InstallID string   `json:"install_id"`
	Text      string   `json:"text"`
	Image     *picture `json:"image"`
}

type picture struct {
	MediaType string `json:"media_type"`
	Data      []byte `json:"data"` // encoding/json decodes the base64
}

// problem is an error for the phone, which goes by the code and shows a text of its own.
type problem struct {
	status  int
	Code    string `json:"code"`
	Message string `json:"message"`
}

func (s *server) handleRead(w http.ResponseWriter, r *http.Request) {
	started := time.Now()
	// Set before anything can fail, so that the phone can name every answer it got.
	id := newRequestID()
	w.Header().Set("X-Request-Id", id)
	found, cost, failed := s.read(w, r, id)
	status := http.StatusOK
	if failed != nil {
		status = failed.status
		writeJSON(w, status, map[string]*problem{"error": failed})
	} else {
		writeJSON(w, status, found)
	}
	// Never the announcement, the install id or the address.
	log.Printf("read id=%s status=%d ms=%d input=%d stored=%d cached=%d output=%d claude_request=%s",
		id, status, time.Since(started).Milliseconds(),
		cost.input, cost.stored, cost.cached, cost.output, cost.requestID)
}

// newRequestID is short enough for a user to type into a report. It is random, so it tells nothing about the sender.
func newRequestID() string {
	var random [3]byte
	// Never returns an error: the program stops if the system has no randomness.
	_, _ = rand.Read(random[:])
	return fmt.Sprintf("%X", random)
}

func (s *server) read(w http.ResponseWriter, r *http.Request, id string) (reply, spent, *problem) {
	now := s.now()
	if wait := s.minute.take(clientAddress(r, s.trustProxy), now); wait > 0 {
		w.Header().Set("Retry-After", strconv.Itoa(int(math.Ceil(wait.Seconds()))))
		// The phone looks for an answer only after it has sent everything.
		_, _ = io.Copy(io.Discard, http.MaxBytesReader(w, r.Body, maxBody))
		return reply{}, spent{}, &problem{http.StatusTooManyRequests, "rate_limited", "too many requests this minute"}
	}
	request, failed := decode(w, r)
	if failed == nil {
		failed = request.check()
	}
	if failed != nil {
		return reply{}, spent{}, failed
	}
	if s.reader == nil {
		return reply{}, spent{}, &problem{http.StatusServiceUnavailable, "reader_unavailable", "no key set"}
	}
	if !s.usage.take(request.InstallID, now) {
		return reply{}, spent{}, &problem{http.StatusTooManyRequests, "quota_used_up", "the daily limit is reached"}
	}

	ctx, cancel := context.WithTimeout(r.Context(), s.timeout)
	defer cancel()
	found, cost, err := s.reader.read(ctx, request)
	if cost.input > 0 {
		s.usage.addTokens(cost, now)
	}
	switch {
	case err == nil:
		return found, cost, nil
	case errors.Is(err, errNotReadable):
		return reply{}, cost, &problem{http.StatusUnprocessableEntity, "not_readable", "no usable answer"}
	case errors.Is(err, errTooLong):
		return reply{}, cost, &problem{http.StatusRequestEntityTooLarge, "too_long", "too much for one answer"}
	case errors.Is(ctx.Err(), context.DeadlineExceeded):
		return reply{}, cost, timedOut("no answer in time")
	}
	// ctx is done when the phone hung up. Claude was working by then, so that request still counts.
	if cost.input == 0 && ctx.Err() == nil {
		s.usage.giveBack(request.InstallID, now)
	}
	logFailure(id, err)
	if isRefused(err) {
		return reply{}, cost, &problem{http.StatusInternalServerError, "reader_refused", "Claude refused this server"}
	}
	return reply{}, cost, &problem{http.StatusServiceUnavailable, "reader_unavailable", "the reader could not be used"}
}

// isRefused tells whether trying again is useless until the team has looked at the key, the credit or the model.
func isRefused(err error) bool {
	var fromClaude *anthropic.Error
	if !errors.As(err, &fromClaude) {
		return false
	}
	if fromClaude.StatusCode == http.StatusTooManyRequests {
		// The spend limit of the month. Any other 429 is over in a minute.
		return fromClaude.ErrorCode() == "enforced_spend_limit_reached"
	}
	return fromClaude.StatusCode < http.StatusInternalServerError
}

// logFailure leaves out the message of an API error, because it can repeat a part of the request.
func logFailure(id string, err error) {
	var fromClaude *anthropic.Error
	if errors.As(err, &fromClaude) {
		log.Printf("claude id=%s status=%d type=%s code=%s",
			id, fromClaude.StatusCode, fromClaude.Type(), fromClaude.ErrorCode())
		return
	}
	if errors.Is(err, context.Canceled) {
		log.Printf("claude id=%s the phone hung up", id)
		return
	}
	log.Printf("claude id=%s not reached: %v", id, err)
}

func decode(w http.ResponseWriter, r *http.Request) (readRequest, *problem) {
	body, err := io.ReadAll(http.MaxBytesReader(w, r.Body, maxBody))
	var tooLarge *http.MaxBytesError
	if errors.As(err, &tooLarge) {
		return readRequest{}, &problem{http.StatusRequestEntityTooLarge, "too_long", "the request is over 6 MB"}
	}
	if errors.Is(err, os.ErrDeadlineExceeded) {
		return readRequest{}, timedOut("the upload took too long")
	}
	var request readRequest
	if err == nil {
		err = json.Unmarshal(body, &request)
	}
	if err != nil {
		return readRequest{}, badRequest("send one JSON object")
	}
	return request, nil
}

// timedOut is a 503 as well. A 504 would fit better, but Cloudflare puts a page of its own in the place of any 502 or
// 504, and then the phone gets neither the code nor the id of the request.
func timedOut(message string) *problem {
	return &problem{http.StatusServiceUnavailable, "timed_out", message}
}

func badRequest(message string) *problem {
	return &problem{http.StatusBadRequest, "bad_request", message}
}

var (
	installIDPattern = regexp.MustCompile(`^[a-zA-Z0-9-]{8,64}$`)
	pictureTypes     = []string{"image/jpeg", "image/png", "image/gif", "image/webp"}
)

func (request readRequest) check() *problem {
	if !installIDPattern.MatchString(request.InstallID) {
		return badRequest("install_id is missing or malformed")
	}
	if request.Image == nil && strings.TrimSpace(request.Text) == "" {
		return badRequest("text or image is missing")
	}
	if request.Image != nil && request.Text != "" {
		return badRequest("send either text or image, not both")
	}
	if utf8.RuneCountInString(request.Text) > maxText {
		return &problem{http.StatusRequestEntityTooLarge, "too_long", "the text is over 6,000 characters"}
	}
	if request.Image != nil {
		// What the bytes are counts, not what the sender says they are.
		kind := http.DetectContentType(request.Image.Data)
		if !slices.Contains(pictureTypes, kind) || kind != request.Image.MediaType {
			return &problem{http.StatusUnsupportedMediaType, "image_invalid", "not a JPEG, PNG, GIF or WebP picture"}
		}
	}
	return nil
}

// clientAddress believes X-Real-IP only when the request comes from our own proxy; anyone else could make one up.
// For IPv6 it gives the /64 network, because one connection usually has all the addresses in it.
func clientAddress(r *http.Request, trustProxy bool) string {
	remote, err := netip.ParseAddrPort(r.RemoteAddr)
	if err != nil {
		return r.RemoteAddr
	}
	address := remote.Addr().Unmap()
	if trustProxy && (address.IsLoopback() || address.IsPrivate()) {
		if sender, err := netip.ParseAddr(r.Header.Get("X-Real-IP")); err == nil {
			address = sender.Unmap()
		}
	}
	if address.Is6() {
		return netip.PrefixFrom(address, 64).Masked().String()
	}
	return address.String()
}

// minuteLimit remembers when each address asked during the last minute.
type minuteLimit struct {
	mu    sync.Mutex
	calls map[string][]time.Time
}

// take counts one request, or gives the time to wait when the address has used up its minute.
func (l *minuteLimit) take(address string, now time.Time) time.Duration {
	l.mu.Lock()
	defer l.mu.Unlock()
	for known, times := range l.calls {
		times = slices.DeleteFunc(times, func(t time.Time) bool { return now.Sub(t) >= time.Minute })
		if len(times) == 0 {
			delete(l.calls, known)
		} else {
			l.calls[known] = times
		}
	}
	times := l.calls[address]
	if len(times) >= maxPerMinute {
		return time.Minute - now.Sub(times[0])
	}
	l.calls[address] = append(times, now)
	return 0
}

func writeJSON(w http.ResponseWriter, status int, value any) {
	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	w.Header().Set("Cache-Control", "no-store")
	w.WriteHeader(status)
	_ = json.NewEncoder(w).Encode(value)
}
