package main

import (
	"slices"
	"strings"
	"testing"
)

func cleaned(item foundItem) foundItem {
	return clean(reply{Items: []foundItem{item}}, false).Items[0]
}

func TestClock(t *testing.T) {
	tests := map[string]string{
		"10:00": "10:00", " 07:30 ": "07:30", "23:59": "23:59", "24:00": "24:00",
		"9:30": "09:30", "0:00": "00:00",
		"": "", "9:60": "", "24:01": "", "10.00": "", "12:60": "", "jam 10": "", ":30": "", "1030": "",
	}
	for said, want := range tests {
		if got := clock(said); got != want {
			t.Errorf("clock(%q) = %q, want %q", said, got, want)
		}
	}
}

func TestCleanNumbers(t *testing.T) {
	item := cleaned(foundItem{
		Date:         saidDate{Day: 32, Month: 13, Year: 27, InDays: 401},
		OldDate:      saidDate{Day: -1, Month: 100, Year: 2027, InDays: 3},
		ShiftDays:    -7,
		ShiftMinutes: 99999,
	})
	// 32 and 13 stay, so that the phone can say that there is no such date.
	if item.Date != (saidDate{Day: 32, Month: 13}) {
		t.Errorf("got date %+v", item.Date)
	}
	if item.OldDate != (saidDate{Year: 2027, InDays: 3}) {
		t.Errorf("got old date %+v", item.OldDate)
	}
	if item.ShiftDays != -7 || item.ShiftMinutes != 0 {
		t.Errorf("got shift %d days, %d minutes", item.ShiftDays, item.ShiftMinutes)
	}
}

func TestCleanLengths(t *testing.T) {
	long := strings.Repeat("é", 400)
	link := "https://forms.example/" + long
	short := strings.Repeat("é", maxField)
	item := cleaned(foundItem{
		Title: "  " + long, Note: long, Link: " " + link + "\n",
		Quotes: quotes{Title: long, Date: long, Time: long, Place: long, Bring: long, Old: long},
	})
	if item.Title != short || item.Note != strings.Repeat("é", maxNote) {
		t.Errorf("got title %q, note %q", item.Title, item.Note)
	}
	if item.Quotes != (quotes{Title: short, Date: short, Time: short, Place: short, Bring: short, Old: short}) {
		t.Errorf("got quotes %+v", item.Quotes)
	}
	if item.Link != link {
		t.Errorf("got link %q", item.Link)
	}
}

func TestCleanNumbersThatAreAlmostRight(t *testing.T) {
	item := cleaned(foundItem{EndTime: "11.40", OldStartTime: "8:00", ShiftDays: 401, ShiftMinutes: 48 * 60})
	if item.EndTime != "" || item.OldStartTime != "08:00" {
		t.Errorf("got end %q, old start %q", item.EndTime, item.OldStartTime)
	}
	// "Diundur 48 jam" is two days, only more than a week is nonsense.
	if item.ShiftDays != 0 || item.ShiftMinutes != 48*60 {
		t.Errorf("got shift %d days, %d minutes", item.ShiftDays, item.ShiftMinutes)
	}
}

// Without its words a new hour is lost, and the phone says that nothing changed.
func TestAnHourThatIsNoneKeepsItsWords(t *testing.T) {
	tests := []struct {
		name  string
		item  foundItem
		words string
		check bool
	}{
		{"start", foundItem{StartTime: "24:30", Quotes: quotes{Time: "jam 24.30"}}, "jam 24.30", true},
		{"no quote", foundItem{StartTime: "13:60"}, "13:60", true},
		{"words", foundItem{StartTime: "malam", TimeWords: "ba'da Isya"}, "ba'da Isya", true},
		{"end", foundItem{StartTime: "22:00", EndTime: "24:30", Quotes: quotes{Time: "22.00-24.30"}}, "", true},
		{"right", foundItem{StartTime: "9:30", EndTime: "24:00", Quotes: quotes{Time: "9.30"}}, "", false},
		{"empty", foundItem{StartTime: " "}, "", false},
	}
	for _, test := range tests {
		item := cleaned(test.item)
		if item.TimeWords != test.words || slices.Contains(item.Unsure, "time") != test.check {
			t.Errorf("%s: got words %q, unsure %q", test.name, item.TimeWords, item.Unsure)
		}
	}
}

// A timetable has more rows than one screen shows, and none of them may get lost without a word.
func TestNothingIsLeftOut(t *testing.T) {
	bring := slices.Repeat([]string{"laptop"}, 25)
	found := clean(reply{Items: slices.Repeat([]foundItem{{Bring: append(bring, " ")}}, 40)}, false)
	if len(found.Items) != 40 || !slices.Equal(found.Items[39].Bring, bring) {
		t.Errorf("got %d items, the last with %q", len(found.Items), found.Items[len(found.Items)-1].Bring)
	}
}

func TestCleanLists(t *testing.T) {
	item := cleaned(foundItem{Unsure: []string{"time", "course"}})
	if !slices.Equal(item.Unsure, []string{"time"}) {
		t.Errorf("got unsure %q", item.Unsure)
	}
	// A nil list would become null, and the phone is promised a list.
	if item.Bring == nil {
		t.Error("bring is nil")
	}
}

func TestSourceTextOnlyForPictures(t *testing.T) {
	found := reply{SourceText: strings.Repeat("é", 7000)}
	if got := clean(found, true).SourceText; got != strings.Repeat("é", maxText) {
		t.Errorf("got %d bytes of source_text for a picture", len(got))
	}
	if got := clean(found, false).SourceText; got != "" {
		t.Errorf("got source_text %q for a text", got)
	}
}
