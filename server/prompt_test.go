package main

import (
	"encoding/json"
	"reflect"
	"slices"
	"strings"
	"testing"
)

type schemaPart struct {
	Ref        string                `json:"$ref"`
	Required   []string              `json:"required"`
	Properties map[string]schemaPart `json:"properties"`
	Items      *schemaPart           `json:"items"`
	Enum       []string              `json:"enum"`
	Defs       map[string]schemaPart `json:"$defs"`
}

func readSchema(t *testing.T) (schema, item schemaPart) {
	t.Helper()
	if err := json.Unmarshal(replySchema, &schema); err != nil {
		t.Fatal(err)
	}
	if schema.Properties["items"].Items == nil {
		t.Fatal("no items in the schema")
	}
	return schema, *schema.Properties["items"].Items
}

// A name that is only in the schema is dropped without an error, and the phone never sees that field.
func TestSchemaHasTheNamesOfReply(t *testing.T) {
	schema, item := readSchema(t)
	wantNames(t, schema, reply{})
	wantNames(t, item, foundItem{})
	wantNames(t, item.Properties["quotes"], quotes{})
	wantNames(t, schema.Defs["said_date"], saidDate{})
	for _, name := range []string{"date", "old_date"} {
		if item.Properties[name].Ref != "#/$defs/said_date" {
			t.Errorf("%s has ref %q", name, item.Properties[name].Ref)
		}
	}
}

// The phone takes a word it does not know for the default one, without an error: a cancellation would become new.
// WireTest.kt has the same lists for the other side.
func TestSchemaHasTheWordsOfThePhone(t *testing.T) {
	schema, item := readSchema(t)
	date := schema.Defs["said_date"]
	for _, words := range []struct{ name, got, want string }{
		{"action", list(item.Properties["action"]), "new change cancel"},
		{"kind", list(item.Properties["kind"]), "class exam deadline meeting other"},
		{"unsure", list(*item.Properties["unsure"].Items), "title date time place bring"},
		{"weekday", list(date.Properties["weekday"]), "none monday tuesday wednesday thursday friday saturday sunday"},
		{"relative", list(date.Properties["relative"]),
			"none today tomorrow day_after_tomorrow in_days this next this_week next_week this_month next_month"},
	} {
		if words.got != words.want {
			t.Errorf("%s: schema has %q, want %q", words.name, words.got, words.want)
		}
	}
}

func list(part schemaPart) string {
	return strings.Join(part.Enum, " ")
}

func wantNames(t *testing.T, part schemaPart, value any) {
	t.Helper()
	var want, got []string
	for i := range reflect.TypeOf(value).NumField() {
		name, _, _ := strings.Cut(reflect.TypeOf(value).Field(i).Tag.Get("json"), ",")
		want = append(want, name)
	}
	for name := range part.Properties {
		got = append(got, name)
	}
	slices.Sort(want)
	slices.Sort(got)
	slices.Sort(part.Required)
	if !slices.Equal(got, want) || !slices.Equal(part.Required, want) {
		t.Errorf("%T: schema has %q, requires %q, want %q", value, got, part.Required, want)
	}
}
