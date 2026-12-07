package main

import (
	"fmt"
	"strings"
	"testing"
	"time"
)

func TestTelegramSensitiveCallbackIsOpaqueAndSingleUse(t *testing.T) {
	resetTelegramCallbackRefsForTest()
	secret := "device_do_delete_private-device-id"
	ref := telegramSensitiveCallback(secret)
	if strings.Contains(ref, "private-device-id") || len(ref) > 64 {
		t.Fatalf("callback reference leaked payload or is too long: %q", ref)
	}
	resolved, ok := consumeTelegramCallback(ref)
	if !ok || resolved != secret {
		t.Fatalf("callback did not resolve: %q, %v", resolved, ok)
	}
	if _, ok := consumeTelegramCallback(ref); ok {
		t.Fatal("callback reference was accepted twice")
	}
}

func TestTelegramStaleCallbackIsRejected(t *testing.T) {
	resetTelegramCallbackRefsForTest()
	if _, ok := resolveTelegramCallback("r_missing"); ok {
		t.Fatal("unknown callback reference must be stale")
	}
}

func TestAdminCallbackAuthorizationRequiresActorAndPrivateAdminChat(t *testing.T) {
	if !isAuthorizedAdminCallback(42, 42, 42) {
		t.Fatal("valid private admin callback was rejected")
	}
	for _, tc := range []struct{ actor, chat int64 }{{7, 42}, {42, -100}, {7, -100}, {0, 42}} {
		if isAuthorizedAdminCallback(42, tc.actor, tc.chat) {
			t.Fatalf("unauthorized callback accepted: actor=%d chat=%d", tc.actor, tc.chat)
		}
	}
}

func TestAdminCallbackClassifier(t *testing.T) {
	for _, data := range []string{"panel_main", "r_deadbeef", "push_send", "nt_refresh", "usercard_secret", "server_restart"} {
		if !isAdminTelegramCallback(data) {
			t.Fatalf("admin callback %q was not classified", data)
		}
	}
	for _, data := range []string{"cabinet_profile", "support_menu", "cabdev_device"} {
		if isAdminTelegramCallback(data) {
			t.Fatalf("user callback %q was classified as admin", data)
		}
	}
}

func TestSanitizeTelegramLogOutput(t *testing.T) {
	got := sanitizeTelegramLogOutput("start bot-token=abc123 jwt_secret=xyz token", "token")
	for _, secret := range []string{"abc123", "xyz", "token"} {
		if strings.Contains(got, secret) {
			t.Fatalf("secret %q leaked in %q", secret, got)
		}
	}
}

func TestCancelAnyTelegramWizardClearsAllState(t *testing.T) {
	tgState = TelegramState{
		WaitingForLabel:          true,
		WaitingExtendDays:        true,
		WaitingBulkExtendDays:    true,
		WaitingUserMessage:       true,
		TargetPassword:           "secret",
		TargetUserSubscriptionID: "subscription",
		NotificationStage:        notificationStageMessage,
		PushStage:                pushStageTitle,
	}
	if !cancelAnyTelegramWizard() {
		t.Fatal("active wizard was not detected")
	}
	if tgState.WaitingForLabel || tgState.WaitingExtendDays || tgState.WaitingBulkExtendDays || tgState.WaitingUserMessage || tgState.NotificationStage != "" || tgState.PushStage != "" || tgState.TargetPassword != "" || tgState.TargetUserSubscriptionID != "" {
		t.Fatalf("wizard state was not cleared: %+v", tgState)
	}
}

func TestClampTelegramPage(t *testing.T) {
	for _, tc := range []struct{ page, count, wantPage, wantPages int }{
		{-1, 0, 0, 1},
		{0, 8, 0, 1},
		{0, 9, 0, 2},
		{20, 9, 1, 2},
	} {
		page, pages := clampTelegramPage(tc.page, tc.count)
		if page != tc.wantPage || pages != tc.wantPages {
			t.Fatalf("clamp(%d,%d)=(%d,%d), want (%d,%d)", tc.page, tc.count, page, pages, tc.wantPage, tc.wantPages)
		}
	}
}

func TestSnapshotTelegramUsersFilters(t *testing.T) {
	oldDB := db
	defer func() { db = oldDB }()
	now := time.Now()
	db = &Database{
		Users: map[string]*UserAccount{
			"active@example.com": {Email: "active@example.com", SubscriptionStatus: "active", SubscriptionID: "active"},
		},
		Passwords: map[string]*PasswordEntry{
			"active":  {Label: "С email", ExpiresAt: now.Add(30 * 24 * time.Hour).Unix()},
			"soon":    {Label: "Без почты", ExpiresAt: now.Add(2 * 24 * time.Hour).Unix()},
			"expired": {Label: "Истекший", ExpiresAt: now.Add(-time.Hour).Unix()},
			"blocked": {Label: "Заблокированный", ExpiresAt: now.Add(30 * 24 * time.Hour).Unix(), IsDeactivated: true},
		},
		Devices: map[string]*ClientDevice{},
	}
	if got := len(snapshotTelegramUsers("all")); got != 4 {
		t.Fatalf("all=%d, want 4", got)
	}
	if got := snapshotTelegramUsers("expiring"); len(got) != 1 || got[0].subscriptionID != "soon" {
		t.Fatalf("expiring=%v, want subscription soon", got)
	}
	if got := snapshotTelegramUsers("expired"); len(got) != 1 || got[0].subscriptionID != "expired" {
		t.Fatalf("expired=%v, want subscription expired", got)
	}
	if got := snapshotTelegramUsers("blocked"); len(got) != 1 || got[0].subscriptionID != "blocked" {
		t.Fatalf("blocked=%v, want subscription blocked", got)
	}
}

func TestCommandNameStripsTelegramArguments(t *testing.T) {
	if got := commandName("/start payload"); got != "/start" {
		t.Fatalf("commandName=%q", got)
	}
}

func TestResolveAdminUserSearchUsesExistingSafeIdentifiers(t *testing.T) {
	oldDB := db
	defer func() { db = oldDB }()
	db = &Database{
		Users: map[string]*UserAccount{
			"ivan@example.com": {Email: "ivan@example.com", TelegramID: 4242, SubscriptionID: "sub-ivan"},
		},
		Passwords: map[string]*PasswordEntry{
			"sub-phone":    {Label: "Мой телефон"},
			"sub-computer": {Label: "Мой компьютер"},
			"sub-ivan":     {Label: "Иван"},
		},
	}
	queries := map[string]string{
		"Мой телефон":      "sub-phone",
		"Мой компьютер":    "sub-computer",
		"Иван":             "sub-ivan",
		"IVAN@example.com": "sub-ivan",
		"4242":             "sub-ivan",
		"sub-ivan":         "sub-ivan",
	}
	for query, want := range queries {
		if got, ok := resolveAdminUserSearch(query); !ok || got != want {
			t.Fatalf("resolveAdminUserSearch(%q)=(%q,%v)", query, got, ok)
		}
	}
	if _, ok := resolveAdminUserSearch("missing"); ok {
		t.Fatal("unknown user was resolved")
	}
}

func TestSnapshotTelegramUsersIncludesEverySubscription(t *testing.T) {
	oldDB := db
	defer func() { db = oldDB }()
	db = &Database{
		Users: map[string]*UserAccount{
			"with@example.com": {Email: "with@example.com", SubscriptionID: "with-email"},
		},
		Passwords: map[string]*PasswordEntry{
			"with-email":       {Label: "С почтой"},
			"without-email":    {Label: "Мой телефон"},
			"with-custom-name": {Label: "Пользовательское имя"},
			"without-name":     {},
		},
	}

	rows := snapshotTelegramUsers("all")
	if len(rows) != len(db.Passwords) {
		t.Fatalf("all=%d, subscriptions=%d", len(rows), len(db.Passwords))
	}
	seen := make(map[string]bool, len(rows))
	for _, row := range rows {
		seen[row.subscriptionID] = true
		if row.subscriptionID == "without-email" && (row.name != "Мой телефон" || row.email != "") {
			t.Fatalf("subscription without email has unexpected row: %+v", row)
		}
	}
	for subscriptionID := range db.Passwords {
		if !seen[subscriptionID] {
			t.Fatalf("subscription %q is missing from users list", subscriptionID)
		}
	}
}

func TestTelegramUsersStatisticsUseEverySubscription(t *testing.T) {
	oldDB := db
	defer func() { db = oldDB }()
	db = &Database{
		Users: map[string]*UserAccount{
			"one@example.com": {Email: "one@example.com", SubscriptionID: "with-email"},
		},
		Passwords: map[string]*PasswordEntry{
			"with-email":    {Label: "С почтой"},
			"without-email": {Label: "Без почты"},
		},
	}

	if got := len(snapshotTelegramUsers("all")); got != 2 {
		t.Fatalf("statistics total=%d, want 2", got)
	}
}

func TestTelegramUsersPaginationKeepsSubscriptionsWithoutEmail(t *testing.T) {
	oldDB := db
	defer func() { db = oldDB }()
	db = &Database{
		Users:     map[string]*UserAccount{},
		Passwords: map[string]*PasswordEntry{},
	}
	for i := 0; i < telegramListPageSize+3; i++ {
		subscriptionID := fmt.Sprintf("sub-%02d", i)
		db.Passwords[subscriptionID] = &PasswordEntry{Label: fmt.Sprintf("Без email %02d", i)}
	}

	rows := snapshotTelegramUsers("all")
	first, firstPage, pages := paginateTelegramUsers(rows, 0)
	second, secondPage, secondPages := paginateTelegramUsers(rows, 1)
	if firstPage != 0 || secondPage != 1 || pages != 2 || secondPages != 2 {
		t.Fatalf("unexpected pagination: first=%d/%d second=%d/%d", firstPage, pages, secondPage, secondPages)
	}
	if len(first)+len(second) != len(db.Passwords) {
		t.Fatalf("pages contain %d rows, want %d", len(first)+len(second), len(db.Passwords))
	}
	for _, row := range append(first, second...) {
		if row.email != "" {
			t.Fatalf("unexpected email for %q: %q", row.subscriptionID, row.email)
		}
	}
}

func TestAdminUserCardSupportsSubscriptionWithoutEmail(t *testing.T) {
	oldDB := db
	defer func() { db = oldDB }()
	db = &Database{
		Users: map[string]*UserAccount{},
		Passwords: map[string]*PasswordEntry{
			"manual-subscription": {
				Label:      "Мой телефон",
				MaxDevices: 3,
				DeviceIDs:  []string{"device-1", "device-2"},
			},
		},
		Devices: map[string]*ClientDevice{
			"device-1": {DeviceID: "device-1"},
			"device-2": {DeviceID: "device-2"},
		},
	}

	snapshot, err := loadAdminUserCardSnapshot("manual-subscription")
	if err != nil {
		t.Fatalf("loadAdminUserCardSnapshot() error: %v", err)
	}
	text := buildAdminUserCardText(snapshot)
	for _, want := range []string{"Название: Мой телефон", "Email: —", "Статус подписки: Активна", "Количество устройств: 2/3"} {
		if !strings.Contains(text, want) {
			t.Fatalf("card does not contain %q:\n%s", want, text)
		}
	}
}

func TestSubscriptionWizardRejectsStalePlanAndPortsCallbacks(t *testing.T) {
	tgState = TelegramState{}
	if telegramSubscriptionWizardReadyForPlan() || telegramSubscriptionWizardReadyForPorts() {
		t.Fatal("empty state accepted a wizard callback")
	}
	tgState = TelegramState{WaitingForPlan: true, TempLabel: "client", TempMaxDevs: 1}
	if !telegramSubscriptionWizardReadyForPlan() {
		t.Fatal("valid plan state was rejected")
	}
	tgState.WaitingForPlan = false
	tgState.TempPlan = "month"
	if !telegramSubscriptionWizardReadyForPorts() {
		t.Fatal("valid ports state was rejected")
	}
}
