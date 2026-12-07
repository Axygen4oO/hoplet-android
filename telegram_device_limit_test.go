package main

import (
	"strings"
	"testing"
	"time"
)

const deviceLimitTestSubscriptionID = "private-subscription-password"

func deviceLimitTestDatabase(limit int, deviceIDs ...string) *Database {
	return &Database{
		Users: map[string]*UserAccount{
			"admin-target@example.com": {
				Email:          "admin-target@example.com",
				SubscriptionID: deviceLimitTestSubscriptionID,
				DeviceLimit:    limit,
			},
		},
		Passwords: map[string]*PasswordEntry{
			deviceLimitTestSubscriptionID: {
				Label:      "Основная подписка",
				MaxDevices: limit,
				DeviceIDs:  append([]string(nil), deviceIDs...),
			},
		},
		Devices:        map[string]*ClientDevice{},
		Orders:         map[string]*Order{},
		SupportTickets: map[string]*SupportTicket{},
	}
}

func manualDeviceLimitTestDatabase(subscriptionID, label string, limit int) *Database {
	return &Database{
		Users: map[string]*UserAccount{},
		Passwords: map[string]*PasswordEntry{
			subscriptionID: {
				Label:      label,
				MaxDevices: limit,
			},
		},
		Devices:        map[string]*ClientDevice{},
		Orders:         map[string]*Order{},
		SupportTickets: map[string]*SupportTicket{},
	}
}

func recordedButtonCallback(request telegramRecordedRequest, label string) (string, bool) {
	markup, ok := request.Body["reply_markup"].(map[string]interface{})
	if !ok {
		return "", false
	}
	rows, ok := markup["inline_keyboard"].([]interface{})
	if !ok {
		return "", false
	}
	for _, rawRow := range rows {
		row, _ := rawRow.([]interface{})
		for _, rawButton := range row {
			button, _ := rawButton.(map[string]interface{})
			if button["text"] == label {
				callback, ok := button["callback_data"].(string)
				return callback, ok
			}
		}
	}
	return "", false
}

func TestAdminSubscriptionCardShowsOpaqueDeviceLimitButton(t *testing.T) {
	resetTelegramCallbackRefsForTest()
	withNotificationTestDB(t, deviceLimitTestDatabase(3), func(_ string) {
		withTelegramRecorder(t, func(recorder *telegramRecorderTransport) {
			renderAdminUserCard("token", 1, 0, false, deviceLimitTestSubscriptionID)
			if recorder.requestCount() == 0 {
				t.Fatal("subscription card was not rendered")
			}
			callback, ok := recordedButtonCallback(recorder.requests[len(recorder.requests)-1], "📱 Изменить лимит устройств")
			if !ok {
				t.Fatal("device limit button is missing from subscription card")
			}
			if strings.Contains(callback, deviceLimitTestSubscriptionID) {
				t.Fatalf("callback_data leaked subscription password: %q", callback)
			}
			resolved, ok := resolveTelegramCallback(callback)
			if !ok || resolved != "user_limit_start_"+deviceLimitTestSubscriptionID {
				t.Fatalf("unexpected opaque callback: %q, %v", resolved, ok)
			}
		})
	})
}

func TestAdminDeviceLimitWizardStartsAndAcceptsValidInteger(t *testing.T) {
	defer resetAdminUserCardState()
	withNotificationTestDB(t, deviceLimitTestDatabase(3), func(_ string) {
		withTelegramRecorder(t, func(recorder *telegramRecorderTransport) {
			if !handleAdminDeviceLimitCallback("token", 1, "user_limit_start_"+deviceLimitTestSubscriptionID, 10) {
				t.Fatal("device limit start callback was not handled")
			}
			if !tgState.WaitingUserDeviceLimit || tgState.TargetUserSubscriptionID != deviceLimitTestSubscriptionID {
				t.Fatalf("wizard did not start: %+v", tgState)
			}
			if !strings.Contains(recorder.lastText(), "Текущее значение: 3") {
				t.Fatalf("unexpected wizard prompt: %q", recorder.lastText())
			}

			if !handleAdminDeviceLimitInput("token", 1, " 5 ") {
				t.Fatal("valid device limit was not handled")
			}
			if tgState.WaitingUserDeviceLimit || !tgState.PendingUserDeviceLimit || tgState.WizardDevices != 5 {
				t.Fatalf("valid input did not advance to confirmation: %+v", tgState)
			}
			for _, want := range []string{"Подписка: Основная подписка", "Текущий лимит: 3", "Новый лимит: 5"} {
				if !strings.Contains(recorder.lastText(), want) {
					t.Fatalf("confirmation does not contain %q: %q", want, recorder.lastText())
				}
			}
		})
	})
}

func TestAdminDeviceLimitWorksForSubscriptionsWithoutEmail(t *testing.T) {
	for _, tc := range []struct {
		name           string
		subscriptionID string
		label          string
	}{
		{name: "custom phone name", subscriptionID: "manual-phone-subscription", label: "Мой телефон"},
		{name: "custom work name", subscriptionID: "manual-work-subscription", label: "Рабочий VPN"},
		{name: "empty name", subscriptionID: "manual-empty-subscription", label: ""},
	} {
		t.Run(tc.name, func(t *testing.T) {
			resetTelegramCallbackRefsForTest()
			defer resetAdminUserCardState()
			database := manualDeviceLimitTestDatabase(tc.subscriptionID, tc.label, 2)
			withNotificationTestDB(t, database, func(_ string) {
				withTelegramRecorder(t, func(recorder *telegramRecorderTransport) {
					renderAdminUserCard("token", 1, 0, false, tc.subscriptionID)
					callback, ok := recordedButtonCallback(recorder.requests[len(recorder.requests)-1], "📱 Изменить лимит устройств")
					if !ok {
						t.Fatal("manual subscription card has no device limit button")
					}
					resolved, ok := consumeTelegramCallback(callback)
					if !ok || resolved != "user_limit_start_"+tc.subscriptionID {
						t.Fatalf("manual subscription callback resolved incorrectly: %q, %v", resolved, ok)
					}
					handleAdminDeviceLimitCallback("token", 1, resolved, 10)
					handleAdminDeviceLimitInput("token", 1, "4")
					handleAdminDeviceLimitCallback("token", 1, "user_limit_confirm", 11)

					if database.Passwords[tc.subscriptionID].MaxDevices != 4 {
						t.Fatalf("manual subscription limit=%d, want 4", database.Passwords[tc.subscriptionID].MaxDevices)
					}
					if !strings.Contains(recorder.lastText(), "Количество устройств: 0/4") {
						t.Fatalf("refreshed manual subscription card has old limit: %q", recorder.lastText())
					}
				})
			})
		})
	}
}

func TestAdminDeviceLimitUsesSubscriptionIDWithoutCrossUpdating(t *testing.T) {
	const firstID = "manual-first-subscription"
	const secondID = "manual-second-subscription"
	database := manualDeviceLimitTestDatabase(firstID, "Дом", 2)
	database.Passwords[secondID] = &PasswordEntry{Label: "Рабочий VPN", MaxDevices: 3}

	withNotificationTestDB(t, database, func(_ string) {
		if _, err := adminChangeSubscriptionDeviceLimitByID(secondID, 3, 6); err != nil {
			t.Fatalf("second manual subscription update failed: %v", err)
		}
		if database.Passwords[firstID].MaxDevices != 2 {
			t.Fatal("updating second subscription changed the first one")
		}
		if database.Passwords[secondID].MaxDevices != 6 {
			t.Fatal("selected subscription was not updated")
		}
	})
}

func TestAdminDeviceLimitDoesNotUseEmailToSelectSubscription(t *testing.T) {
	const linkedID = "linked-email-subscription"
	const manualID = "manual-same-label-subscription"
	database := &Database{
		Users: map[string]*UserAccount{
			"same@example.com": {
				Email:          "same@example.com",
				SubscriptionID: linkedID,
				DeviceLimit:    2,
			},
		},
		Passwords: map[string]*PasswordEntry{
			linkedID: {Label: "same@example.com", MaxDevices: 2},
			manualID: {Label: "same@example.com", MaxDevices: 3},
		},
		Devices:        map[string]*ClientDevice{},
		Orders:         map[string]*Order{},
		SupportTickets: map[string]*SupportTicket{},
	}

	withNotificationTestDB(t, database, func(_ string) {
		if _, err := adminChangeSubscriptionDeviceLimitByID(manualID, 3, 7); err != nil {
			t.Fatalf("manual subscription update failed: %v", err)
		}
		if database.Passwords[manualID].MaxDevices != 7 {
			t.Fatal("manual subscription selected by ID was not updated")
		}
		if database.Passwords[linkedID].MaxDevices != 2 || database.Users["same@example.com"].DeviceLimit != 2 {
			t.Fatal("matching email or label redirected the update to another subscription")
		}
	})
}

func TestAdminDeviceLimitWizardRejectsInvalidInputWithoutReset(t *testing.T) {
	defer resetAdminUserCardState()
	withTelegramRecorder(t, func(recorder *telegramRecorderTransport) {
		for _, input := range []string{"три", "2.5", "-1", "0", "11"} {
			tgState = TelegramState{
				WaitingUserDeviceLimit:   true,
				TargetUserSubscriptionID: deviceLimitTestSubscriptionID,
				WizardDeviceLimitCurrent: 3,
			}
			if !handleAdminDeviceLimitInput("token", 1, input) {
				t.Fatalf("invalid input %q was not handled", input)
			}
			if !tgState.WaitingUserDeviceLimit || tgState.TargetUserSubscriptionID != deviceLimitTestSubscriptionID {
				t.Fatalf("invalid input %q reset the wizard: %+v", input, tgState)
			}
			if !strings.Contains(recorder.lastText(), "Некорректное количество устройств") {
				t.Fatalf("unexpected validation message for %q: %q", input, recorder.lastText())
			}
		}
	})
}

func TestAdminDeviceLimitWizardClearsOnCancelHomeStartAndPanel(t *testing.T) {
	withTelegramRecorder(t, func(_ *telegramRecorderTransport) {
		setActive := func() {
			tgState = TelegramState{
				WaitingUserDeviceLimit:   true,
				TargetUserSubscriptionID: deviceLimitTestSubscriptionID,
			}
		}
		assertCleared := func(action string) {
			t.Helper()
			if tgState.WaitingUserDeviceLimit || tgState.PendingUserDeviceLimit || tgState.TargetUserSubscriptionID != "" {
				t.Fatalf("%s did not clear the wizard: %+v", action, tgState)
			}
		}

		setActive()
		if !handleCommand("token", 1, "/cancel", nil) {
			t.Fatal("/cancel was not handled")
		}
		assertCleared("/cancel")

		setActive()
		if !handleCallback("token", 1, "panel_main", 10, "", nil) {
			t.Fatal("Home callback was not handled")
		}
		assertCleared("Home")

		for _, command := range []string{"/start", "/panel"} {
			setActive()
			if !handleCommand("token", 1, command, nil) {
				t.Fatalf("%s was not handled", command)
			}
			assertCleared(command)
		}
	})
}

func TestAdminDeviceLimitWizardRestartReplacesPreviousState(t *testing.T) {
	defer resetAdminUserCardState()
	withNotificationTestDB(t, deviceLimitTestDatabase(4), func(_ string) {
		withTelegramRecorder(t, func(_ *telegramRecorderTransport) {
			tgState = TelegramState{
				PendingUserDeviceLimit:   true,
				TargetUserSubscriptionID: "old-subscription",
				WizardDevices:            9,
			}
			handleAdminDeviceLimitCallback("token", 1, "user_limit_start_"+deviceLimitTestSubscriptionID, 10)
			if !tgState.WaitingUserDeviceLimit || tgState.PendingUserDeviceLimit || tgState.WizardDevices != 0 || tgState.WizardDeviceLimitCurrent != 4 {
				t.Fatalf("wizard restart kept stale state: %+v", tgState)
			}
		})
	})
}

func TestAdminDeviceLimitConfirmationIsSingleUseAndRefreshesCard(t *testing.T) {
	resetTelegramCallbackRefsForTest()
	defer resetAdminUserCardState()
	database := deviceLimitTestDatabase(5, "device-1", "device-2", "device-3")
	withNotificationTestDB(t, database, func(_ string) {
		withTelegramRecorder(t, func(recorder *telegramRecorderTransport) {
			handleAdminDeviceLimitCallback("token", 1, "user_limit_start_"+deviceLimitTestSubscriptionID, 10)
			handleAdminDeviceLimitInput("token", 1, "2")
			confirmation := recorder.requests[len(recorder.requests)-1]
			confirmRef, ok := recordedButtonCallback(confirmation, "✅ Подтвердить")
			if !ok {
				t.Fatal("confirmation button is missing")
			}
			resolved, ok := consumeTelegramCallback(confirmRef)
			if !ok || resolved != "user_limit_confirm" {
				t.Fatalf("confirmation callback did not resolve: %q, %v", resolved, ok)
			}
			if !handleAdminDeviceLimitCallback("token", 1, resolved, 10) {
				t.Fatal("confirmation was not handled")
			}

			if database.Users["admin-target@example.com"].DeviceLimit != 2 || database.Passwords[deviceLimitTestSubscriptionID].MaxDevices != 2 {
				t.Fatal("device limit was not changed in both subscription models")
			}
			if len(database.Passwords[deviceLimitTestSubscriptionID].DeviceIDs) != 3 {
				t.Fatal("decreasing the limit removed existing devices")
			}
			if !database.Passwords[deviceLimitTestSubscriptionID].canConnectAndBind("device-1") {
				t.Fatal("existing device was blocked after limit decrease")
			}
			if database.Passwords[deviceLimitTestSubscriptionID].canConnectAndBind("new-device") {
				t.Fatal("new device was accepted while bound devices exceed the limit")
			}

			texts := make([]string, 0, recorder.requestCount())
			for _, request := range recorder.requests {
				if text, _ := request.Body["text"].(string); text != "" {
					texts = append(texts, text)
				}
			}
			joined := strings.Join(texts, "\n")
			if !strings.Contains(joined, "✅ Лимит устройств изменён\n\nБыло: 5\nСтало: 2") {
				t.Fatalf("success message is missing: %q", joined)
			}
			if !strings.Contains(recorder.lastText(), "Количество устройств: 3/2") {
				t.Fatalf("refreshed card does not show the new limit: %q", recorder.lastText())
			}

			database.Users["admin-target@example.com"].DeviceLimit = 7
			database.Passwords[deviceLimitTestSubscriptionID].MaxDevices = 7
			if _, ok := consumeTelegramCallback(confirmRef); ok {
				t.Fatal("confirmation callback was accepted twice")
			}
			if database.Passwords[deviceLimitTestSubscriptionID].MaxDevices != 7 {
				t.Fatal("replayed confirmation changed the limit")
			}
		})
	})
}

func TestAdminDeviceLimitStaleCallbackAndAPIErrorAreSafe(t *testing.T) {
	resetTelegramCallbackRefsForTest()
	defer resetAdminUserCardState()

	ref := telegramSensitiveCallback("user_limit_confirm")
	telegramCallbackRefs.Lock()
	item := telegramCallbackRefs.items[ref]
	item.expiresAt = time.Now().Add(-time.Second)
	telegramCallbackRefs.items[ref] = item
	telegramCallbackRefs.Unlock()
	if _, ok := consumeTelegramCallback(ref); ok {
		t.Fatal("expired device limit callback was accepted")
	}

	database := deviceLimitTestDatabase(3)
	delete(database.Passwords, deviceLimitTestSubscriptionID)
	withNotificationTestDB(t, database, func(_ string) {
		withTelegramRecorder(t, func(recorder *telegramRecorderTransport) {
			tgState = TelegramState{
				PendingUserDeviceLimit:   true,
				TargetUserSubscriptionID: deviceLimitTestSubscriptionID,
				WizardDeviceLimitCurrent: 3,
				WizardDevices:            4,
			}
			handleAdminDeviceLimitCallback("token", 1, "user_limit_confirm", 10)
			if !strings.Contains(recorder.lastText(), "подписка не найдена") {
				t.Fatalf("API error was not explained: %q", recorder.lastText())
			}
			if strings.Contains(recorder.lastText(), deviceLimitTestSubscriptionID) {
				t.Fatal("API error leaked subscription password")
			}
		})
	})
}

func TestChangeSubscriptionDeviceLimitValidationAndBoundDevices(t *testing.T) {
	for _, limit := range []int{-1, 0, 11} {
		if err := validateSubscriptionDeviceLimit(limit); err == nil {
			t.Fatalf("invalid limit %d was accepted", limit)
		}
	}
	for _, limit := range []int{1, 10} {
		if err := validateSubscriptionDeviceLimit(limit); err != nil {
			t.Fatalf("valid limit %d was rejected: %v", limit, err)
		}
	}

	database := deviceLimitTestDatabase(5, "device-1", "device-2", "device-3")
	withNotificationTestDB(t, database, func(_ string) {
		if _, err := adminChangeSubscriptionDeviceLimitByID(deviceLimitTestSubscriptionID, 5, 1); err != nil {
			t.Fatalf("server service rejected supported limit decrease: %v", err)
		}
		entry := database.Passwords[deviceLimitTestSubscriptionID]
		if entry.MaxDevices != 1 || len(entry.DeviceIDs) != 3 {
			t.Fatalf("unexpected state after decrease: limit=%d devices=%v", entry.MaxDevices, entry.DeviceIDs)
		}
	})
}
