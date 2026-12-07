package main

import (
	"context"
	"errors"
	"fmt"
	"log"
	"net/http"
	"net/url"
	"strconv"
	"strings"
	"time"

	"github.com/google/uuid"
)

var teamsAcquireCallSlot func(context.Context) error
var errTeamsQueueDenied = errors.New("сервер отклонил запрос на создание звонка VK Teams")

func teamsCallSlotAcquirer(endpoint, deviceID, password string) (func(context.Context) error, error) {
	target, err := url.Parse(endpoint)
	if err != nil || target.Scheme != "https" || target.Host == "" || target.User != nil {
		return nil, errors.New("очереди звонков VK Teams требуется HTTPS")
	}
	client := &http.Client{
		Timeout:       8 * time.Second,
		CheckRedirect: func(*http.Request, []*http.Request) error { return http.ErrUseLastResponse },
	}
	return func(ctx context.Context) error {
		form := url.Values{
			"device_id":  {deviceID},
			"password":   {password},
			"request_id": {uuid.NewString()},
		}.Encode()
		return waitForTeamsQueue(ctx, client, target.String(), form)
	}, nil
}

func waitForTeamsQueue(ctx context.Context, client *http.Client, endpoint, form string) error {
	waiting := false
	defer func() {
		if waiting {
			log.Print("TEAMS_WAIT_MILLIS|0")
		}
	}()
	for {
		if ctx.Err() != nil {
			return ctx.Err()
		}
		req, err := http.NewRequestWithContext(ctx, http.MethodPost, endpoint, strings.NewReader(form))
		if err != nil {
			return err
		}
		req.Header.Set("Content-Type", "application/x-www-form-urlencoded")
		resp, err := client.Do(req)
		wait := 2 * time.Second
		if err == nil {
			resp.Body.Close()
			switch resp.StatusCode {
			case http.StatusNoContent:
				return nil
			case http.StatusUnauthorized, http.StatusForbidden:
				return errTeamsQueueDenied
			case http.StatusTooManyRequests, http.StatusServiceUnavailable:
				wait = max(wait, retryAfterDelay(resp.Header.Get("Retry-After"), time.Now()))
			default:
				if resp.StatusCode < 500 {
					return fmt.Errorf("очередь звонков VK Teams: HTTP %d", resp.StatusCode)
				}
			}
		}
		waiting = true
		if !pauseForTeamsCall(ctx, wait) {
			return ctx.Err()
		}
	}
}

func retryAfterDelay(header string, now time.Time) time.Duration {
	header = strings.TrimSpace(header)
	const maxSeconds = (1<<63 - 1) / uint64(time.Second)
	if seconds, err := strconv.ParseUint(header, 10, 64); err == nil {
		return time.Duration(min(seconds, maxSeconds)) * time.Second
	}
	if at, err := http.ParseTime(header); err == nil {
		return max(0, at.Sub(now))
	}
	return 0
}

func waitForTeamsCall(ctx context.Context, delay time.Duration) bool {
	defer log.Print("TEAMS_WAIT_MILLIS|0")
	return pauseForTeamsCall(ctx, delay)
}

func pauseForTeamsCall(ctx context.Context, delay time.Duration) bool {
	if ctx.Err() != nil {
		return false
	}
	log.Printf("TEAMS_WAIT_MILLIS|%d", delay.Milliseconds())
	timer := time.NewTimer(delay)
	defer timer.Stop()
	select {
	case <-ctx.Done():
		return false
	case <-timer.C:
		return true
	}
}
