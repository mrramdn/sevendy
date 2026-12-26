// Sevendy's server: it holds the Claude key and turns one announcement into a list of agenda items.
package main

import (
	"context"
	"errors"
	"fmt"
	"log"
	"net"
	"net/http"
	"os"
	"os/signal"
	"slices"
	"strconv"
	"strings"
	"syscall"
	"time"
)

type config struct {
	addr          string
	dataDir       string
	key           string
	model         string
	effort        string
	dailyLimit    int
	limitPerPhone int
	trustProxy    bool
}

func env(name, fallback string) string {
	if value := os.Getenv(name); value != "" {
		return value
	}
	return fallback
}

func loadConfig() (config, error) {
	c := config{
		addr:       env("APP_ADDR", "127.0.0.1:8080"),
		dataDir:    env("DATA_DIR", "data"),
		model:      env("READ_MODEL", "claude-opus-5-6"),
		effort:     env("READ_EFFORT", "medium"),
		trustProxy: os.Getenv("TRUST_PROXY") == "true",
	}
	if !slices.Contains([]string{"low", "medium", "high"}, c.effort) {
		return config{}, errors.New("READ_EFFORT must be low, medium or high")
	}
	var err error
	if c.dailyLimit, err = positive("DAILY_LIMIT", "100"); err != nil {
		return config{}, err
	}
	if c.limitPerPhone, err = positive("DAILY_LIMIT_PER_PHONE", "30"); err != nil {
		return config{}, err
	}
	c.key, err = loadKey()
	return c, err
}

func positive(name, fallback string) (int, error) {
	number, err := strconv.Atoi(env(name, fallback))
	if err != nil || number < 1 {
		return 0, fmt.Errorf("%s must be a whole number above 0", name)
	}
	return number, nil
}

// loadKey gives "" when no key is set. The server then still starts, so the rest of it can be tried out.
func loadKey() (string, error) {
	if key := strings.TrimSpace(os.Getenv("ANTHROPIC_API_KEY")); key != "" {
		return key, nil
	}
	path := os.Getenv("ANTHROPIC_API_KEY_FILE")
	if path == "" {
		return "", nil
	}
	content, err := os.ReadFile(path)
	if err != nil {
		return "", err
	}
	return strings.TrimSpace(string(content)), nil
}

// healthCheck lets the container probe itself, because its image has no shell and no curl.
func healthCheck() int {
	_, port, err := net.SplitHostPort(env("APP_ADDR", "127.0.0.1:8080"))
	if err != nil {
		return 1
	}
	client := http.Client{Timeout: 3 * time.Second}
	response, err := client.Get("http://127.0.0.1:" + port + "/health")
	if err != nil {
		return 1
	}
	response.Body.Close()
	if response.StatusCode != http.StatusOK {
		return 1
	}
	return 0
}

func main() {
	if len(os.Args) == 2 && os.Args[1] == "health" {
		os.Exit(healthCheck())
	}
	c, err := loadConfig()
	if err != nil {
		log.Fatal("cannot start: ", err)
	}
	counts, err := openUsage(c.dataDir, c.dailyLimit, c.limitPerPhone)
	if err != nil {
		log.Fatal("cannot start: ", err)
	}
	var claude *reader
	if c.key == "" {
		log.Print("no Claude key set, /v1/read answers 503")
	} else {
		claude = newReader(c.key, c.model, c.effort)
	}

	// Writing may start only after the upload and the wait for Claude, so its limit covers both.
	httpServer := &http.Server{
		Addr:              c.addr,
		Handler:           newServer(claude, counts, c.trustProxy).handler(),
		ReadHeaderTimeout: 5 * time.Second,
		ReadTimeout:       uploadTimeout,
		WriteTimeout:      uploadTimeout + claudeTimeout + 10*time.Second,
		IdleTimeout:       60 * time.Second,
		MaxHeaderBytes:    16 << 10,
	}
	ctx, stop := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer stop()
	finished := make(chan struct{})
	go func() {
		<-ctx.Done()
		stop() // a second Ctrl+C ends the program at once
		// Answers that are already paid for still reach the phone.
		shutdown, cancel := context.WithTimeout(context.Background(), claudeTimeout+5*time.Second)
		defer cancel()
		_ = httpServer.Shutdown(shutdown)
		close(finished)
	}()

	log.Printf("listening on %s, model %s, effort %s", c.addr, c.model, c.effort)
	if err := httpServer.ListenAndServe(); !errors.Is(err, http.ErrServerClosed) {
		log.Fatal("stopped: ", err)
	}
	// ListenAndServe returns as soon as the shutdown starts, not when it is done.
	<-finished
}
