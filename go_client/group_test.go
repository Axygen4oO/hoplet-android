package main

import (
	"context"
	"errors"
	"slices"
	"testing"
)

func TestFetchGroupTurnCredentialsGuestAlternatives(t *testing.T) {
	authRequired := &CallUnavailableError{Message: "Call requires auth:"}
	closed := &CallUnavailableError{Message: "Call not found"}
	network := errors.New("connection interrupted")
	hashes := []string{"first", "second", "third"}

	tests := []struct {
		name         string
		tryOther     bool
		failures     map[string]error
		wantAttempts []string
		wantHash     string
		wantErr      error
	}{
		{
			name:         "available first link",
			tryOther:     true,
			wantAttempts: []string{"first"},
			wantHash:     "first",
		},
		{
			name:         "restricted and closed links before a usable guest link",
			tryOther:     true,
			failures:     map[string]error{"first": authRequired, "second": closed},
			wantAttempts: hashes,
			wantHash:     "third",
		},
		{
			name:         "all guest links rejected",
			tryOther:     true,
			failures:     map[string]error{"first": authRequired, "second": authRequired, "third": closed},
			wantAttempts: hashes,
			wantErr:      errNoGuestCallLink,
		},
		{
			name:         "network error does not iterate links",
			tryOther:     true,
			failures:     map[string]error{"first": network},
			wantAttempts: []string{"first"},
			wantErr:      network,
		},
		{
			name:         "regular group uses its assigned link",
			failures:     map[string]error{"first": authRequired},
			wantAttempts: []string{"first"},
			wantErr:      authRequired,
		},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			var attempts []string
			fetch := func(_ context.Context, hash string, streamID int) (string, string, []string, error) {
				attempts = append(attempts, hash)
				if err := tt.failures[hash]; err != nil {
					return "", "", nil, err
				}
				return "user", "pass", []string{"example.invalid:3478"}, nil
			}
			hash, creds, err := fetchGroupTurnCredentials(context.Background(), 1, hashes, 0, tt.tryOther, fetch)
			if !errors.Is(err, tt.wantErr) || hash != tt.wantHash || !slices.Equal(attempts, tt.wantAttempts) {
				t.Fatalf("hash=%q, attempts=%v, error=%v", hash, attempts, err)
			}
			if err == nil && (creds == nil || creds.CacheStreamID != 100 || len(creds.TurnURLs) != 1) {
				t.Fatalf("unexpected credentials metadata: %#v", creds)
			}
		})
	}
}
