package main

import (
	"cmp"
	"context"
	"encoding/base64"
	"encoding/json"
	"errors"
	"net/http"
	"regexp"
	"slices"
	"strings"

	"github.com/anthropics/anthropic-sdk-go/v2"
	"github.com/anthropics/anthropic-sdk-go/v2/option"
)

const (
	maxAnswerTokens = 12_000
	maxField        = 200
	maxNote         = 300
)

var (
	// errNotReadable means that Claude answered, but not with something the phone can use.
	errNotReadable = errors.New("no usable answer")
	// errTooLong means that there is more in the message than fits in one answer.
	errTooLong = errors.New("the answer does not fit")
)

// stopSchemaFailed is a stop reason the SDK has no name for yet: the answer never matched replySchema.
const stopSchemaFailed anthropic.BetaStopReason = "schema_enforcement_failed"

type reader struct {
	client anthropic.Client
	model  string
	effort string
}

// spent is what one announcement cost, over all tries, in tokens. Stored are those of the instructions that Claude put
// away for the next request, cached those that it still had from the one before.
type spent struct {
	input, stored, cached, output int64
	requestID                     string
}

// add counts every attempt. When one model declines and another answers, both are billed, but the counts at the top are
// only those of the one that answered.
func (s *spent) add(usage anthropic.BetaUsage) {
	attempts := usage.Iterations
	if len(attempts) == 0 {
		attempts = anthropic.BetaIterationsUsage{{
			InputTokens:              usage.InputTokens,
			CacheCreationInputTokens: usage.CacheCreationInputTokens,
			CacheReadInputTokens:     usage.CacheReadInputTokens,
			OutputTokens:             usage.OutputTokens,
		}}
	}
	for _, attempt := range attempts {
		s.input += attempt.InputTokens
		s.stored += attempt.CacheCreationInputTokens
		s.cached += attempt.CacheReadInputTokens
		s.output += attempt.OutputTokens
	}
}

// newReader takes extra options so that the tests can point it at a fake Claude.
func newReader(key, model, effort string, extra ...option.RequestOption) *reader {
	options := []option.RequestOption{
		option.WithoutEnvironmentDefaults(),
		option.WithAPIKey(key),
		// The SDK would wait as long as Claude asks, and that can be longer than the phone waits for us.
		option.WithMaxRetries(0),
	}
	return &reader{client: anthropic.NewClient(append(options, extra...)...), model: model, effort: effort}
}

// read asks Claude what the announcement says. A broken answer is asked for once more.
func (r *reader) read(ctx context.Context, request readRequest) (reply, spent, error) {
	params := anthropic.BetaMessageNewParams{
		Model:     r.model,
		MaxTokens: maxAnswerTokens,
		// The instructions are the same every time, and longer than any announcement. Claude keeps them for five
		// minutes, and a class reads its message at about the same time.
		System: []anthropic.BetaTextBlockParam{{
			Text:         systemPrompt,
			CacheControl: anthropic.NewBetaCacheControlEphemeralParam(),
		}},
		Messages: []anthropic.BetaMessageParam{userMessage(request)},
		OutputConfig: anthropic.BetaOutputConfigParam{
			Effort: anthropic.BetaOutputConfigEffort(r.effort),
			Format: anthropic.BetaJSONOutputFormatParam{Schema: replySchema},
		},
		// Another model reads the announcement when the first one declines it.
		Fallbacks: anthropic.BetaFallbacksParamOfDefault(),
		Betas:     []anthropic.AnthropicBeta{anthropic.AnthropicBetaServerSideFallback2026_07_01},
	}
	var cost spent
	for range 2 {
		var response *http.Response
		answer, err := r.client.Beta.Messages.New(ctx, params, option.WithResponseInto(&response))
		if response != nil {
			cost.requestID = response.Header.Get("request-id")
		}
		if err != nil {
			return reply{}, cost, err
		}
		cost.add(answer.Usage)

		switch answer.StopReason {
		case anthropic.BetaStopReasonEndTurn:
			if found, ok := parse(answer); ok {
				return clean(found, request.Image != nil), cost, nil
			}
		case anthropic.BetaStopReasonMaxTokens:
			// The timetable of a whole study programme, for example. Asking again takes as long and ends the same.
			return reply{}, cost, errTooLong
		case stopSchemaFailed:
			// Not in the agreed shape: a second try can go well.
		default:
			// A refusal, or something this server never asked for. Asking again gives the same.
			return reply{}, cost, errNotReadable
		}
	}
	return reply{}, cost, errNotReadable
}

func userMessage(request readRequest) anthropic.BetaMessageParam {
	if request.Image == nil {
		return anthropic.NewBetaUserMessage(anthropic.NewBetaTextBlock(textBefore + request.Text + textAfter))
	}
	return anthropic.NewBetaUserMessage(
		anthropic.NewBetaImageBlock(anthropic.BetaBase64ImageSourceParam{
			Data:      base64.StdEncoding.EncodeToString(request.Image.Data),
			MediaType: anthropic.BetaBase64ImageSourceMediaType(request.Image.MediaType),
		}),
		anthropic.NewBetaTextBlock(pictureRequest),
	)
}

// parse reads the JSON from the last text block; thinking and fallback notes can stand before it.
func parse(answer *anthropic.BetaMessage) (reply, bool) {
	text := ""
	for _, block := range answer.Content {
		if block.Type == "text" {
			text = block.Text
		}
	}
	var found reply
	err := json.Unmarshal([]byte(text), &found)
	return found, err == nil && found.Items != nil
}

// clean removes what the phone cannot use. The phone itself checks what Claude says against the message.
func clean(found reply, fromPicture bool) reply {
	if fromPicture {
		found.SourceText = cut(found.SourceText, maxText)
	} else {
		found.SourceText = ""
	}
	for i := range found.Items {
		cleanItem(&found.Items[i])
	}
	return found
}

func cleanItem(item *foundItem) {
	short := []*string{
		&item.Title, &item.Course, &item.TimeWords, &item.Place,
		&item.Quotes.Title, &item.Quotes.Date, &item.Quotes.Time,
		&item.Quotes.Place, &item.Quotes.Bring, &item.Quotes.Old,
	}
	for _, field := range short {
		*field = cut(*field, maxField)
	}
	item.Note = cut(item.Note, maxNote)

	saidStart, saidEnd := cut(item.StartTime, maxField), cut(item.EndTime, maxField)
	item.StartTime = clock(saidStart)
	item.EndTime = clock(saidEnd)
	noStart := saidStart != "" && item.StartTime == ""
	noEnd := saidEnd != "" && item.EndTime == ""
	// An hour such as 24.30 stays in words. Without them the phone would say that nothing changed.
	if noStart && item.TimeWords == "" {
		item.TimeWords = cmp.Or(item.Quotes.Time, saidStart)
	}
	item.OldStartTime = clock(item.OldStartTime)
	cleanDate(&item.Date)
	cleanDate(&item.OldDate)
	item.ShiftDays = within(item.ShiftDays, -400, 400)
	item.ShiftMinutes = within(item.ShiftMinutes, -7*24*60, 7*24*60)

	// A link is never cut: half an address leads nowhere.
	item.Link = strings.TrimSpace(item.Link)

	bring := []string{}
	for _, thing := range item.Bring {
		if thing = cut(thing, maxField); thing != "" {
			bring = append(bring, thing)
		}
	}
	item.Bring = bring

	// The phone skips an unknown word in a field of its own, but not in a list.
	unsure := []string{}
	for _, field := range item.Unsure {
		if slices.Contains([]string{"title", "date", "time", "place", "bring"}, field) {
			unsure = append(unsure, field)
		}
	}
	if (noStart || noEnd) && !slices.Contains(unsure, "time") {
		unsure = append(unsure, "time")
	}
	item.Unsure = unsure
}

// cleanDate lets a day such as 32 through: the phone has to see it to say that the date does not exist.
func cleanDate(date *saidDate) {
	date.Day = within(date.Day, 0, 99)
	date.Month = within(date.Month, 0, 99)
	date.Year = within(date.Year, 2000, 2100)
	date.InDays = within(date.InDays, 0, 400)
}

func within(number, lowest, highest int) int {
	if number < lowest || number > highest {
		return 0
	}
	return number
}

// 24:00 is allowed, the phone turns it into 23:59 and asks the user to check it.
var clockPattern = regexp.MustCompile(`^(([01][0-9]|2[0-3]):[0-5][0-9]|24:00)$`)

func clock(text string) string {
	text = strings.TrimSpace(text)
	if len(text) == len("9:30") {
		text = "0" + text
	}
	if !clockPattern.MatchString(text) {
		return ""
	}
	return text
}

// cut counts characters, not bytes, so it never splits one.
func cut(text string, limit int) string {
	characters := []rune(strings.TrimSpace(text))
	return string(characters[:min(len(characters), limit)])
}
