package main

// The answer for the phone, and at the same time the shape Claude fills in. The names match core/Wire.kt and
// replySchema in prompt.go.

type reply struct {
	Items      []foundItem `json:"items"`
	SourceText string      `json:"source_text"`
}

type foundItem struct {
	Action       string   `json:"action"`
	Kind         string   `json:"kind"`
	Title        string   `json:"title"`
	Course       string   `json:"course"`
	Date         saidDate `json:"date"`
	StartTime    string   `json:"start_time"`
	EndTime      string   `json:"end_time"`
	TimeWords    string   `json:"time_words"`
	OldDate      saidDate `json:"old_date"`
	OldStartTime string   `json:"old_start_time"`
	ShiftDays    int      `json:"shift_days"`
	ShiftMinutes int      `json:"shift_minutes"`
	Weekly       bool     `json:"weekly"`
	Place        string   `json:"place"`
	Link         string   `json:"link"`
	Bring        []string `json:"bring"`
	Note         string   `json:"note"`
	Quotes       quotes   `json:"quotes"`
	Unsure       []string `json:"unsure"`
}

type saidDate struct {
	Weekday  string `json:"weekday"`
	Day      int    `json:"day"`
	Month    int    `json:"month"`
	Year     int    `json:"year"`
	Relative string `json:"relative"`
	InDays   int    `json:"in_days"`
}

type quotes struct {
	Title string `json:"title"`
	Date  string `json:"date"`
	Time  string `json:"time"`
	Place string `json:"place"`
	Bring string `json:"bring"`
	Old   string `json:"old"`
}
