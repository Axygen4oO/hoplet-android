package main

import (
	"crypto/rand"
	"encoding/hex"
	"strings"
	"sync"
	"time"
)

func isAdminTelegramCallback(data string) bool {
	if strings.HasPrefix(data, "r_") {
		return true
	}
	for _, prefix := range []string{
		"panel_", "subs_", "users_", "devices_", "push_", "notify_", "nt", "bulk_extend_",
		"viewpass_", "getfile_", "react_", "deact_", "unbind_", "expiremenu_", "extend_", "setdays_",
		"confirm_delsub_", "delsub_", "delpass_", "deldev_", "device_", "usercard_", "user_", "plan_", "ports_", "server_", "backlist", "mainlink",
	} {
		if data == prefix || strings.HasPrefix(data, prefix) {
			return true
		}
	}
	return false
}

const telegramCallbackRefTTL = 30 * time.Minute

type telegramCallbackRef struct {
	data      string
	expiresAt time.Time
}

var telegramCallbackRefs = struct {
	sync.Mutex
	items map[string]telegramCallbackRef
}{items: make(map[string]telegramCallbackRef)}

func isAuthorizedAdminCallback(adminID, actorID, chatID int64) bool {
	return adminID != 0 && actorID == adminID && chatID == adminID
}

// telegramSensitiveCallback keeps subscription IDs, device IDs and other
// credentials out of callback_data. References are deliberately short-lived:
// callbacks from before a process restart are treated as stale, not replayed.
func telegramSensitiveCallback(data string) string {
	var raw [12]byte
	if _, err := rand.Read(raw[:]); err != nil {
		return "stale_callback"
	}
	ref := "r_" + hex.EncodeToString(raw[:])
	now := time.Now()

	telegramCallbackRefs.Lock()
	for key, item := range telegramCallbackRefs.items {
		if !item.expiresAt.After(now) {
			delete(telegramCallbackRefs.items, key)
		}
	}
	telegramCallbackRefs.items[ref] = telegramCallbackRef{data: data, expiresAt: now.Add(telegramCallbackRefTTL)}
	telegramCallbackRefs.Unlock()
	return ref
}

func resolveTelegramCallback(data string) (string, bool) {
	if data == "stale_callback" {
		return "", false
	}
	if len(data) < 2 || data[:2] != "r_" {
		return data, true
	}

	telegramCallbackRefs.Lock()
	item, ok := telegramCallbackRefs.items[data]
	if ok && !item.expiresAt.After(time.Now()) {
		delete(telegramCallbackRefs.items, data)
		ok = false
	}
	telegramCallbackRefs.Unlock()
	if !ok {
		return "", false
	}
	return item.data, true
}

func consumeTelegramCallback(data string) (string, bool) {
	if len(data) < 2 || data[:2] != "r_" {
		return data, true
	}
	telegramCallbackRefs.Lock()
	item, ok := telegramCallbackRefs.items[data]
	delete(telegramCallbackRefs.items, data)
	telegramCallbackRefs.Unlock()
	if !ok || !item.expiresAt.After(time.Now()) {
		return "", false
	}
	return item.data, true
}

func resetTelegramCallbackRefsForTest() {
	telegramCallbackRefs.Lock()
	telegramCallbackRefs.items = make(map[string]telegramCallbackRef)
	telegramCallbackRefs.Unlock()
}
