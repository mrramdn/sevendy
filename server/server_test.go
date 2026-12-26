package main

import (
	"bytes"
	"context"
	"encoding/json"
	"fmt"
	"io"
	"log"
	"net"
	"net/http"
	"net/http/httptest"
	"os"
	"regexp"
	"strings"
	"sync"
	"testing"
	"time"

	"github.com/anthropics/anthropic-sdk-go/v2/option"
)

const phone = "2f1c0000-test"

// testNow stands still, or a test that runs at midnight would look for its counts on the wrong day.
var testNow = time.Date(2027, 1, 4, 10, 32, 0, 0, jakarta)

const announcement = "Guys, kuis Jarkom Jumat 9 Januari jam 10 di Lab 3B ya, bawa laptop"

// One item as Claude would report it from the announcement above.
const quizAnswer = `{"source_text": "", "items": [{
  "action": "new", "kind": "exam", "title": "Kuis Jarkom", "course": "Jarkom",
  "date": {"weekday": "friday", "day": 9, "month": 1, "year": 0, "relative": "none", "in_days": 0},
  "start_time": "10:00", "end_time": "", "time_words": "",
  "old_date": {"weekday": "none", "day": 0, "month": 0, "year": 0, "relative": "none", "in_days": 0},
  "old_start_time": "", "shift_days": 0, "shift_minutes": 0, "weekly": false,
  "place": "Lab 3B", "link": "", "bring": ["laptop"], "note": "",
  "quotes": {"title": "kuis Jarkom", "date": "Jumat 9 Januari", "time": "jam 10", "place": "Lab 3B",
    "bring": "bawa laptop", "old": ""},
  "unsure": ["time"]
}]}`

// fakeClaude gives its answers in order and keeps what it was asked.
type fakeClaude struct {
	mu       sync.Mutex
	answers  []fakeAnswer
	requests []map[string]any
	beta     string
	key      string
	url      string
}

type fakeAnswer struct {
	status int
	body   string
	silent bool // never answers, until the caller gives up
}

func said(stopReason, text string) fakeAnswer {
	body, _ := json.Marshal(map[string]any{
		"id": "msg_test", "type": "message", "role": "assistant", "model": "claude-opus-5-6",
		"stop_reason": stopReason,
		"content": []any{
			map[string]any{"type": "thinking", "thinking": "", "signature": "x"},
			map[string]any{"type": "text", "text": text},
		},
		"usage": map[string]any{
			"input_tokens": 2000, "cache_creation_input_tokens": 40, "cache_read_input_tokens": 5000,
			"output_tokens": 300,
		},
	})
	return fakeAnswer{status: http.StatusOK, body: string(body)}
}

func startClaude(t *testing.T, answers ...fakeAnswer) *fakeClaude {
	fake := &fakeClaude{answers: answers}
	web := httptest.NewServer(fake)
	t.Cleanup(web.Close)
	fake.url = web.URL
	return fake
}

func (f *fakeClaude) ServeHTTP(w http.ResponseWriter, r *http.Request) {
	body, _ := io.ReadAll(r.Body)
	var request map[string]any
	_ = json.Unmarshal(body, &request)

	f.mu.Lock()
	next := fakeAnswer{status: http.StatusInternalServerError, body: `{}`}
	if len(f.requests) < len(f.answers) {
		next = f.answers[len(f.requests)]
	}
	f.requests = append(f.requests, request)
	f.beta = r.Header.Get("anthropic-beta")
	f.key = r.Header.Get("Authorization")
	f.mu.Unlock()

	if next.silent {
		select {
		case <-r.Context().Done():
		case <-time.After(5 * time.Second):
		}
		return
	}
	w.Header().Set("Content-Type", "application/json")
	w.Header().Set("request-id", "req_test")
	w.WriteHeader(next.status)
	_, _ = io.WriteString(w, next.body)
}

func (f *fakeClaude) asked() int {
	f.mu.Lock()
	defer f.mu.Unlock()
	return len(f.requests)
}

func testServer(t *testing.T, fake *fakeClaude) *server {
	counts, err := openUsage(t.TempDir(), 100, 30)
	if err != nil {
		t.Fatal(err)
	}
	var claude *reader
	if fake != nil {
		claude = newReader("test-key", "claude-opus-5-6", "medium", option.WithBaseURL(fake.url))
	}
	s := newServer(claude, counts, false)
	s.now = func() time.Time { return testNow }
	return s
}

func post(s *server, body string) *httptest.ResponseRecorder {
	recorder := httptest.NewRecorder()
	s.handler().ServeHTTP(recorder, httptest.NewRequest(http.MethodPost, "/v1/read", strings.NewReader(body)))
	return recorder
}

func textBody(text string) string {
	body, _ := json.Marshal(map[string]string{"install_id": phone, "text": text})
	return string(body)
}

func pictureBody(mediaType string, data []byte) string {
	body, _ := json.Marshal(map[string]any{
		"install_id": phone,
		"image":      map[string]any{"media_type": mediaType, "data": data},
	})
	return string(body)
}

var requestIDShape = regexp.MustCompile(`^[0-9A-F]{6}$`)

func wantRequestID(t *testing.T, got *httptest.ResponseRecorder) {
	t.Helper()
	if id := got.Header().Get("X-Request-Id"); !requestIDShape.MatchString(id) {
		t.Errorf("got X-Request-Id %q", id)
	}
}

func wantError(t *testing.T, got *httptest.ResponseRecorder, status int, code string) {
	t.Helper()
	wantRequestID(t, got)
	var body struct {
		Error struct{ Code, Message string }
	}
	if err := json.Unmarshal(got.Body.Bytes(), &body); err != nil {
		t.Fatalf("not JSON: %s", got.Body)
	}
	if got.Code != status || body.Error.Code != code || body.Error.Message == "" {
		t.Errorf("got %d %s, want %d %s", got.Code, got.Body, status, code)
	}
}

func wantReply(t *testing.T, got *httptest.ResponseRecorder) reply {
	t.Helper()
	wantRequestID(t, got)
	var found reply
	if err := json.Unmarshal(got.Body.Bytes(), &found); err != nil || got.Code != http.StatusOK {
		t.Fatalf("got %d %s", got.Code, got.Body)
	}
	return found
}

func TestHealth(t *testing.T) {
	recorder := httptest.NewRecorder()
	request := httptest.NewRequest(http.MethodGet, "/health", nil)
	testServer(t, nil).handler().ServeHTTP(recorder, request)
	if recorder.Code != http.StatusOK || strings.TrimSpace(recorder.Body.String()) != `{"status":"ok"}` {
		t.Errorf("got %d %s", recorder.Code, recorder.Body)
	}
}

func TestReadText(t *testing.T) {
	fake := startClaude(t, said("end_turn", quizAnswer))
	s := testServer(t, fake)
	found := wantReply(t, post(s, textBody(announcement)))

	if len(found.Items) != 1 {
		t.Fatalf("got %d items", len(found.Items))
	}
	item := found.Items[0]
	if item.Title != "Kuis Jarkom" || item.Date.Day != 9 || item.Date.Weekday != "friday" || item.StartTime != "10:00" {
		t.Errorf("got %+v", item)
	}

	sent := fake.requests[0]
	if sent["model"] != "claude-opus-5-6" || sent["fallbacks"] != "default" || sent["max_tokens"] != 12000.0 {
		t.Errorf("sent model %v, fallbacks %v, max_tokens %v", sent["model"], sent["fallbacks"], sent["max_tokens"])
	}
	output := sent["output_config"].(map[string]any)
	format := output["format"].(map[string]any)
	if output["effort"] != "medium" || format["type"] != "json_schema" || format["schema"] == nil {
		t.Errorf("sent output_config %v", output)
	}
	if !strings.Contains(fake.beta, "server-side-fallback-2026-07-01") {
		t.Errorf("sent beta %q", fake.beta)
	}
	if fake.key != "Bearer test-key" {
		t.Errorf("sent key %q", fake.key)
	}
	content := sent["messages"].([]any)[0].(map[string]any)["content"].([]any)
	if text := content[0].(map[string]any)["text"]; text != textBefore+announcement+textAfter {
		t.Errorf("sent text %v", text)
	}
	want := tokens{Input: 2000, Stored: 40, Cached: 5000, Output: 300}
	if total := s.usage.file.Tokens[dayOf(testNow)]; total != want {
		t.Errorf("counted %+v, want %+v", total, want)
	}
}

func TestPromptGoesWithEveryRequest(t *testing.T) {
	empty := said("end_turn", `{"source_text": "", "items": []}`)
	fake := startClaude(t, empty, empty)
	s := testServer(t, fake)
	wantReply(t, post(s, textBody(announcement)))
	wantReply(t, post(s, pictureBody("image/jpeg", []byte("\xff\xd8\xff\xe0picture"))))
	for i, sent := range fake.requests {
		system, _ := sent["system"].([]any)
		if len(system) != 1 || system[0].(map[string]any)["text"] != systemPrompt {
			t.Errorf("request %d: sent system %v", i, system)
			continue
		}
		// Without this mark every announcement pays for the whole text again.
		if kept, _ := system[0].(map[string]any)["cache_control"].(map[string]any); kept["type"] != "ephemeral" {
			t.Errorf("request %d: Claude is not asked to keep the instructions", i)
		}
	}
	content := fake.requests[1]["messages"].([]any)[0].(map[string]any)["content"].([]any)
	if len(content) != 2 || content[1].(map[string]any)["text"] != "Read what is in this picture." {
		t.Errorf("sent with the picture: %v", content[1:])
	}
}

func TestReadPicture(t *testing.T) {
	fake := startClaude(t, said("end_turn", `{"source_text": "Rapat besok", "items": []}`))
	found := wantReply(t, post(testServer(t, fake), pictureBody("image/jpeg", []byte("\xff\xd8\xff\xe0picture"))))
	if found.SourceText != "Rapat besok" {
		t.Errorf("got source_text %q", found.SourceText)
	}
	content := fake.requests[0]["messages"].([]any)[0].(map[string]any)["content"].([]any)
	source := content[0].(map[string]any)["source"].(map[string]any)
	if source["type"] != "base64" || source["media_type"] != "image/jpeg" || source["data"] != "/9j/4HBpY3R1cmU=" {
		t.Errorf("sent source %v", source)
	}
}

// Three rows from Claude: both values of weekly have to reach the phone, and no row may get lost.
func TestReadTimetable(t *testing.T) {
	fake := startClaude(t, said("end_turn", `{"source_text": "", "items": [
		{"action": "new", "kind": "class", "title": "Basis Data", "date": {"weekday": "monday"}, "weekly": true},
		{"action": "new", "kind": "class", "title": "Basis Data", "date": {"weekday": "wednesday"}, "weekly": true},
		{"action": "new", "kind": "exam", "title": "UTS Basis Data", "date": {"day": 5, "month": 4}, "weekly": false}]}`))
	got := post(testServer(t, fake), textBody("Senin 08.00 Basis Data, Rabu 10.00 Basis Data, 5 April UTS Basis Data"))
	items := wantReply(t, got).Items
	if len(items) != 3 {
		t.Fatalf("got %d items", len(items))
	}
	if !items[0].Weekly || !items[1].Weekly || items[2].Weekly {
		t.Errorf("got weekly %t, %t and %t", items[0].Weekly, items[1].Weekly, items[2].Weekly)
	}
	if items[0].Date.Weekday != "monday" || items[1].Date.Weekday != "wednesday" {
		t.Errorf("got days %q and %q", items[0].Date.Weekday, items[1].Date.Weekday)
	}
	// The contract with the phone is that the field is always there, also when it is false.
	if strings.Count(got.Body.String(), `"weekly":`) != 3 {
		t.Errorf("got %s", got.Body)
	}
}

func TestBadRequests(t *testing.T) {
	png := []byte("\x89PNG\r\n\x1a\nrest")
	tests := []struct {
		name, body string
		status     int
		code       string
	}{
		{"not JSON", `hello`, 400, "bad_request"},
		{"a list", `[]`, 400, "bad_request"},
		{"two objects", textBody("a") + textBody("b"), 400, "bad_request"},
		{"no install id", `{"text": "kuis"}`, 400, "bad_request"},
		{"short install id", `{"install_id": "abc", "text": "kuis"}`, 400, "bad_request"},
		{"strange install id", `{"install_id": "abc/def/ghi", "text": "kuis"}`, 400, "bad_request"},
		{"nothing to read", textBody(" \n"), 400, "bad_request"},
		{"text and image", `{"install_id": "` + phone + `", "text": "kuis", "image": {}}`, 400, "bad_request"},
		{"text too long", textBody(strings.Repeat("é", 6001)), 413, "too_long"},
		{"body too long", textBody(strings.Repeat("a", maxBody)), 413, "too_long"},
		{"not a picture", pictureBody("image/jpeg", []byte("hello")), 415, "image_invalid"},
		{"another type than it says", pictureBody("image/jpeg", png), 415, "image_invalid"},
	}
	for _, test := range tests {
		t.Run(test.name, func(t *testing.T) {
			fake := startClaude(t)
			wantError(t, post(testServer(t, fake), test.body), test.status, test.code)
			if fake.asked() != 0 {
				t.Error("Claude was asked")
			}
		})
	}
}

func TestLongestTextIsAccepted(t *testing.T) {
	fake := startClaude(t, said("end_turn", `{"source_text": "", "items": []}`))
	got := post(testServer(t, fake), textBody(strings.Repeat("é", 6000)))
	wantReply(t, got)
	if !strings.Contains(got.Body.String(), `"items":[]`) {
		t.Errorf("got %s", got.Body)
	}
}

func TestBrokenAnswerIsAskedOnceMore(t *testing.T) {
	good := said("end_turn", quizAnswer)
	tests := []struct {
		name  string
		first fakeAnswer
	}{
		{"schema failed", said("schema_enforcement_failed", "")},
		{"not JSON", said("end_turn", "Sorry")},
		{"no items", said("end_turn", `{}`)},
	}
	for _, test := range tests {
		t.Run(test.name, func(t *testing.T) {
			fake := startClaude(t, test.first, good)
			s := testServer(t, fake)
			wantReply(t, post(s, textBody(announcement)))
			if total := s.usage.file.Tokens[dayOf(testNow)]; total.Input != 4000 {
				t.Errorf("counted %+v", total)
			}

			fake = startClaude(t, test.first, test.first, good)
			wantError(t, post(testServer(t, fake), textBody(announcement)), 422, "not_readable")
			if fake.asked() != 2 {
				t.Errorf("asked %d times", fake.asked())
			}
		})
	}
}

func TestRefusalIsNotAskedAgain(t *testing.T) {
	fake := startClaude(t, said("refusal", ""), said("end_turn", quizAnswer))
	wantError(t, post(testServer(t, fake), textBody(announcement)), 422, "not_readable")
	if fake.asked() != 1 {
		t.Errorf("asked %d times", fake.asked())
	}
}

func TestAnswerThatDoesNotFitIsNotAskedAgain(t *testing.T) {
	fake := startClaude(t, said("max_tokens", `{"items": [`), said("end_turn", quizAnswer))
	s := testServer(t, fake)
	wantError(t, post(s, textBody(announcement)), 413, "too_long")
	if fake.asked() != 1 || s.usage.file.Requests != 1 {
		t.Errorf("asked %d times, counted %d", fake.asked(), s.usage.file.Requests)
	}
}

func TestAnswerFromAnotherModel(t *testing.T) {
	body := `{"id": "msg_test", "type": "message", "role": "assistant", "model": "claude-opus-4-8",
		"stop_reason": "end_turn", "content": [
			{"type": "fallback", "from": {"model": "claude-opus-5-6"}, "to": {"model": "claude-opus-4-8"}},
			{"type": "text", "text": "One moment."},
			{"type": "text", "text": "{\"source_text\": \"\", \"items\": []}"}],
		"usage": {"input_tokens": 2100, "output_tokens": 300, "iterations": [
			{"type": "message", "model": "claude-opus-5-6", "input_tokens": 2000, "output_tokens": 40,
				"cache_creation_input_tokens": 0, "cache_read_input_tokens": 5000},
			{"type": "fallback_message", "model": "claude-opus-4-8", "input_tokens": 2100, "output_tokens": 300,
				"cache_creation_input_tokens": 5100, "cache_read_input_tokens": 0}]}}`
	fake := startClaude(t, fakeAnswer{status: http.StatusOK, body: body})
	s := testServer(t, fake)
	// The answer is in the last block of text.
	wantReply(t, post(s, textBody(announcement)))
	if fake.asked() != 1 {
		t.Errorf("asked %d times", fake.asked())
	}
	want := tokens{Input: 4100, Stored: 5100, Cached: 5000, Output: 340}
	if total := s.usage.file.Tokens[dayOf(testNow)]; total != want {
		t.Errorf("counted %+v, want both models: %+v", total, want)
	}
}

// The SDK retries by itself unless it is told not to, and can then wait longer than the phone does.
func TestBusyClaudeIsAskedOnce(t *testing.T) {
	for _, status := range []int{429, 500, 529} {
		fake := startClaude(t, fakeAnswer{status: status, body: `{}`}, said("end_turn", quizAnswer))
		wantError(t, post(testServer(t, fake), textBody(announcement)), 503, "reader_unavailable")
		if fake.asked() != 1 {
			t.Errorf("%d: asked %d times", status, fake.asked())
		}
	}
}

func TestErrorAfterAPaidTryIsCounted(t *testing.T) {
	fake := startClaude(t, said("schema_enforcement_failed", ""), fakeAnswer{status: 529, body: `{}`})
	s := testServer(t, fake)
	wantError(t, post(s, textBody(announcement)), 503, "reader_unavailable")
	if s.usage.file.Requests != 1 {
		t.Errorf("counted %d", s.usage.file.Requests)
	}
	if total := s.usage.file.Tokens[dayOf(testNow)]; total.Input != 2000 || total.Output != 300 {
		t.Errorf("counted %+v", total)
	}
}

// A wrong key or no credit stays wrong, so the phone must not say that the server is busy.
func TestClaudeRefusesTheServer(t *testing.T) {
	spendLimit := `{"type": "error", "error": {"type": "rate_limit_error", "message": "limit reached",
		"details": {"error_code": "enforced_spend_limit_reached"}}}`
	answers := []fakeAnswer{{status: 429, body: spendLimit}}
	for _, status := range []int{400, 401, 402, 403, 404} {
		answers = append(answers, fakeAnswer{status: status, body: `{}`})
	}
	for _, answer := range answers {
		s := testServer(t, startClaude(t, answer))
		wantError(t, post(s, textBody(announcement)), 500, "reader_refused")
		if s.usage.file.Requests != 0 {
			t.Errorf("%d: counted %d", answer.status, s.usage.file.Requests)
		}
	}
}

func TestLogHasNothingOfTheMessage(t *testing.T) {
	var lines bytes.Buffer
	log.SetOutput(&lines)
	t.Cleanup(func() { log.SetOutput(os.Stderr) })
	// An error from Claude can repeat a part of what it was sent.
	repeated := `{"type": "error", "error": {"type": "invalid_request_error", "message": "` + announcement + `"}}`
	fake := startClaude(t, said("end_turn", quizAnswer), fakeAnswer{status: 400, body: repeated})
	s := testServer(t, fake)
	post(s, textBody(announcement))
	post(s, textBody(announcement))
	for _, private := range []string{"Jarkom", phone, "192.0.2.1", "test-key"} {
		if strings.Contains(lines.String(), private) {
			t.Errorf("%q is in the log:\n%s", private, &lines)
		}
	}
	if !strings.Contains(lines.String(), "input=2000 stored=40 cached=5000 output=300 claude_request=req_test") {
		t.Errorf("logged\n%s", &lines)
	}
}

func TestLogHasTheRequestID(t *testing.T) {
	var lines bytes.Buffer
	log.SetOutput(&lines)
	t.Cleanup(func() { log.SetOutput(os.Stderr) })
	s := testServer(t, startClaude(t, said("end_turn", quizAnswer), fakeAnswer{status: 529, body: `{}`}))

	answered := post(s, textBody(announcement)).Header().Get("X-Request-Id")
	failed := post(s, textBody(announcement)).Header().Get("X-Request-Id")
	refused := post(s, `hello`).Header().Get("X-Request-Id")

	if answered == failed || failed == refused || answered == refused {
		t.Errorf("got %s, %s and %s, want three different ids", answered, failed, refused)
	}
	for _, line := range []string{
		"read id=" + answered + " status=200 ",
		"claude id=" + failed + " status=529 ",
		"read id=" + failed + " status=503 ",
		"read id=" + refused + " status=400 ",
	} {
		if !strings.Contains(lines.String(), line) {
			t.Errorf("no %q in the log:\n%s", line, &lines)
		}
	}
}

func TestClaudeOutOfReach(t *testing.T) {
	fake := startClaude(t)
	// Nothing listens on port 1.
	fake.url = "http://127.0.0.1:1"
	s := testServer(t, fake)
	wantError(t, post(s, textBody(announcement)), 503, "reader_unavailable")
	if s.usage.file.Requests != 0 {
		t.Errorf("counted %d", s.usage.file.Requests)
	}
}

func TestSlowClaudeIsCounted(t *testing.T) {
	s := testServer(t, startClaude(t, fakeAnswer{silent: true}))
	s.timeout = 50 * time.Millisecond
	wantError(t, post(s, textBody(announcement)), 503, "timed_out")
	if s.usage.file.Requests != 1 {
		t.Errorf("counted %d", s.usage.file.Requests)
	}
}

func TestPhoneThatHangsUpIsCounted(t *testing.T) {
	fake := startClaude(t, fakeAnswer{silent: true})
	s := testServer(t, fake)
	ctx, hangUp := context.WithCancel(context.Background())
	request := httptest.NewRequest(http.MethodPost, "/v1/read", strings.NewReader(textBody(announcement)))
	started := time.Now()
	time.AfterFunc(50*time.Millisecond, hangUp)
	s.handler().ServeHTTP(httptest.NewRecorder(), request.WithContext(ctx))
	// Claude was working by then. The fake one stays silent for 5 seconds.
	if s.usage.file.Requests != 1 || fake.asked() != 1 {
		t.Errorf("counted %d, asked %d times", s.usage.file.Requests, fake.asked())
	}
	if waited := time.Since(started); waited > 2*time.Second {
		t.Errorf("went on for %s after the phone was gone", waited)
	}
}

func TestUploadThatStops(t *testing.T) {
	web := httptest.NewUnstartedServer(testServer(t, startClaude(t)).handler())
	web.Config.ReadTimeout = 100 * time.Millisecond
	web.Start()
	defer web.Close()
	connection, err := net.Dial("tcp", web.Listener.Addr().String())
	if err != nil {
		t.Fatal(err)
	}
	defer connection.Close()
	_, _ = io.WriteString(connection, "POST /v1/read HTTP/1.1\r\nHost: x\r\nContent-Length: 5000\r\n\r\n{\"text\": \"kuis")
	answer, _ := io.ReadAll(connection)
	if got := string(answer); !strings.HasPrefix(got, "HTTP/1.1 503 ") || !strings.Contains(got, `"timed_out"`) {
		t.Errorf("got %s", got)
	}
	if !regexp.MustCompile(`\r\nX-Request-Id: [0-9A-F]{6}\r\n`).Match(answer) {
		t.Errorf("no request id in %s", answer)
	}
}

func TestNoKey(t *testing.T) {
	wantError(t, post(testServer(t, nil), textBody(announcement)), 503, "reader_unavailable")
}

func TestMinuteLimit(t *testing.T) {
	s := testServer(t, nil)
	now := testNow
	s.now = func() time.Time { return now }
	for range 10 {
		wantError(t, post(s, textBody(announcement)), 503, "reader_unavailable")
	}
	now = now.Add(20 * time.Second)
	body := strings.NewReader(textBody(announcement))
	got := httptest.NewRecorder()
	s.handler().ServeHTTP(got, httptest.NewRequest(http.MethodPost, "/v1/read", body))
	wantError(t, got, 429, "rate_limited")
	// A phone that is still sending does not see the answer.
	if body.Len() > 0 {
		t.Errorf("%d bytes were left unread", body.Len())
	}
	if wait := got.Header().Get("Retry-After"); wait != "40" {
		t.Errorf("got Retry-After %q", wait)
	}
	now = now.Add(40 * time.Second)
	wantError(t, post(s, textBody(announcement)), 503, "reader_unavailable")
}

func TestDailyLimit(t *testing.T) {
	good := said("end_turn", quizAnswer)
	s := testServer(t, startClaude(t, good, good))
	s.usage.limitPerPhone = 1
	wantReply(t, post(s, textBody(announcement)))
	wantError(t, post(s, textBody(announcement)), 429, "quota_used_up")

	another := fmt.Sprintf(`{"install_id": "another-phone", "text": %q}`, announcement)
	wantReply(t, post(s, another))
}

func TestClientAddress(t *testing.T) {
	tests := []struct {
		remote, header string
		trustProxy     bool
		want           string
	}{
		{"10.0.0.2:5000", "203.0.113.7", true, "203.0.113.7"},
		{"[::ffff:172.18.0.1]:5000", "203.0.113.7", true, "203.0.113.7"},
		{"127.0.0.1:5000", "203.0.113.7", true, "203.0.113.7"},
		{"[::1]:5000", "203.0.113.7", true, "203.0.113.7"},
		{"10.0.0.2:5000", "203.0.113.7", false, "10.0.0.2"},
		{"198.51.100.4:5000", "203.0.113.7", true, "198.51.100.4"},
		{"10.0.0.2:5000", "nonsense", true, "10.0.0.2"},
		{"10.0.0.2:5000", "2001:db8:1:2:3::4", true, "2001:db8:1:2::/64"},
		{"[2001:db8:1:2:5::6]:5000", "", false, "2001:db8:1:2::/64"},
	}
	for _, test := range tests {
		request := httptest.NewRequest(http.MethodPost, "/v1/read", nil)
		request.RemoteAddr = test.remote
		request.Header.Set("X-Real-IP", test.header)
		if got := clientAddress(request, test.trustProxy); got != test.want {
			t.Errorf("%+v: got %s", test, got)
		}
	}
}
