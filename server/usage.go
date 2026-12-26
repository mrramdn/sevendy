package main

import (
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io/fs"
	"log"
	"os"
	"path/filepath"
	"sync"
	"time"
)

// Jakarta has no summer time, so a fixed offset is enough and no time zone files are needed.
var jakarta = time.FixedZone("WIB", 7*60*60)

type usageFile struct {
	Day      string `json:"day"`
	Requests int    `json:"requests"`
	// Requests per phone today, under the hash of its install id.
	Phones map[string]int `json:"phones"`
	// Tokens per day, kept for the cost report.
	Tokens map[string]tokens `json:"tokens"`
}

// tokens have a price for each kind: stored costs a quarter more than input, cached a twentieth of it.
type tokens struct {
	Input  int64 `json:"input"`
	Stored int64 `json:"stored"`
	Cached int64 `json:"cached"`
	Output int64 `json:"output"`
}

// usage counts requests per day in usage.json, so a restart does not reset the limits.
type usage struct {
	mu            sync.Mutex
	path          string
	limit         int
	limitPerPhone int
	file          usageFile
}

func openUsage(dir string, limit, limitPerPhone int) (*usage, error) {
	if err := os.MkdirAll(dir, 0o700); err != nil {
		return nil, err
	}
	u := &usage{path: filepath.Join(dir, "usage.json"), limit: limit, limitPerPhone: limitPerPhone}
	content, err := os.ReadFile(u.path)
	if err == nil {
		err = json.Unmarshal(content, &u.file)
	}
	if err != nil && !errors.Is(err, fs.ErrNotExist) {
		return nil, fmt.Errorf("cannot read %s: %w", u.path, err)
	}
	if u.file.Phones == nil {
		u.file.Phones = map[string]int{}
	}
	if u.file.Tokens == nil {
		u.file.Tokens = map[string]tokens{}
	}
	return u, nil
}

func dayOf(moment time.Time) string {
	return moment.In(jakarta).Format(time.DateOnly)
}

func hashOf(installID string) string {
	sum := sha256.Sum256([]byte(installID))
	return hex.EncodeToString(sum[:])
}

// take counts one request, or gives false when the limit for everyone or for this phone is reached.
func (u *usage) take(installID string, now time.Time) bool {
	u.mu.Lock()
	defer u.mu.Unlock()
	// Only forward: a slow upload that began before midnight can be counted after the first request of the new day.
	if today := dayOf(now); today > u.file.Day {
		u.file.Day = today
		u.file.Requests = 0
		u.file.Phones = map[string]int{}
	}
	phone := hashOf(installID)
	if u.file.Requests >= u.limit || u.file.Phones[phone] >= u.limitPerPhone {
		return false
	}
	u.file.Requests++
	u.file.Phones[phone]++
	u.save()
	return true
}

// giveBack undoes the take of that moment, unless a new day has started since.
func (u *usage) giveBack(installID string, taken time.Time) {
	u.mu.Lock()
	defer u.mu.Unlock()
	if u.file.Day != dayOf(taken) {
		return
	}
	u.file.Requests--
	u.file.Phones[hashOf(installID)]--
	u.save()
}

func (u *usage) addTokens(cost spent, taken time.Time) {
	u.mu.Lock()
	defer u.mu.Unlock()
	day := dayOf(taken)
	total := u.file.Tokens[day]
	total.Input += cost.input
	total.Stored += cost.stored
	total.Cached += cost.cached
	total.Output += cost.output
	u.file.Tokens[day] = total
	u.save()
}

// save replaces the file in one step, so a crash never leaves half a file. When the disk fails, the counts in memory
// still hold and the phone still gets its answer.
func (u *usage) save() {
	content, err := json.MarshalIndent(u.file, "", "  ")
	if err == nil {
		err = os.WriteFile(u.path+".tmp", content, 0o600)
	}
	if err == nil {
		err = os.Rename(u.path+".tmp", u.path)
	}
	if err != nil {
		log.Print("usage not saved: ", err)
	}
}
