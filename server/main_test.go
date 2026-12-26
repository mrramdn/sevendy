package main

import (
	"os"
	"path/filepath"
	"testing"
)

func TestKeyFromAFile(t *testing.T) {
	path := filepath.Join(t.TempDir(), "key")
	if err := os.WriteFile(path, []byte("test-key\n"), 0o600); err != nil {
		t.Fatal(err)
	}
	t.Setenv("ANTHROPIC_API_KEY", "")
	t.Setenv("ANTHROPIC_API_KEY_FILE", path)
	if key, err := loadKey(); err != nil || key != "test-key" {
		t.Errorf("got %q, %v", key, err)
	}
	t.Setenv("ANTHROPIC_API_KEY_FILE", path+"-missing")
	if _, err := loadKey(); err == nil {
		t.Error("started without its key file")
	}
}
