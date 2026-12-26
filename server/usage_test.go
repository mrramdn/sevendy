package main

import (
	"os"
	"path/filepath"
	"strings"
	"testing"
	"time"
)

func TestUsageSurvivesRestart(t *testing.T) {
	dir := t.TempDir()
	now := time.Date(2027, 1, 4, 10, 0, 0, 0, jakarta)
	counts, err := openUsage(dir, 3, 2)
	if err != nil {
		t.Fatal(err)
	}
	if !counts.take(phone, now) || !counts.take(phone, now) || counts.take(phone, now) {
		t.Error("the limit per phone is not 2")
	}
	counts.addTokens(spent{input: 10, output: 5}, now)

	counts, err = openUsage(dir, 3, 2)
	if err != nil {
		t.Fatal(err)
	}
	if counts.take(phone, now) {
		t.Error("the count per phone is lost")
	}
	if !counts.take("another-phone", now) || counts.take("third-phone", now) {
		t.Error("the limit for everyone is not 3")
	}
	if got := counts.file.Tokens["2027-01-04"]; got != (tokens{Input: 10, Output: 5}) {
		t.Errorf("got tokens %+v", got)
	}

	content, err := os.ReadFile(filepath.Join(dir, "usage.json"))
	if err != nil {
		t.Fatal(err)
	}
	if strings.Contains(string(content), phone) {
		t.Error("the install id is stored as it is")
	}
}

func TestDayChangesInJakarta(t *testing.T) {
	counts, err := openUsage(t.TempDir(), 1, 1)
	if err != nil {
		t.Fatal(err)
	}
	// Midnight in Jakarta is 17:00 UTC.
	before := time.Date(2027, 1, 4, 16, 59, 0, 0, time.UTC)
	after := before.Add(time.Minute)
	if !counts.take(phone, before) || counts.take(phone, before) {
		t.Error("the limit is not 1")
	}
	if !counts.take(phone, after) {
		t.Error("the new day did not start")
	}
	counts.giveBack(phone, before)
	if counts.take(phone, after) {
		t.Error("yesterday's request was given back today")
	}
	counts.giveBack(phone, after)
	if !counts.take(phone, after) {
		t.Error("the request was not given back")
	}
	if counts.take("another-phone", before) || counts.file.Day != "2027-01-05" {
		t.Error("a late request turned the day back")
	}
}

func TestBrokenUsageFileStopsTheStart(t *testing.T) {
	dir := t.TempDir()
	if err := os.WriteFile(filepath.Join(dir, "usage.json"), []byte("{"), 0o600); err != nil {
		t.Fatal(err)
	}
	if _, err := openUsage(dir, 1, 1); err == nil {
		t.Error("opened a broken file")
	}
}
