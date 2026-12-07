package server

import (
	"encoding/json"
	"reflect"
	"strings"
	"testing"
	"time"
)

func TestTelegramCommandsAreInstalledOnlyForAdminChat(t *testing.T) {
	withTelegramRecorder(t, func(recorder *telegramRecorderTransport) {
		if err := installTelegramAdminCommands("token", 42); err != nil {
			t.Fatal(err)
		}
		if recorder.requestCount() != 2 {
			t.Fatal("expected a reset of the public menu and one admin menu")
		}
		public, admin := recorder.requests[0].Body, recorder.requests[1].Body
		if public["scope"].(map[string]interface{})["type"] != "default" || len(public["commands"].([]interface{})) != 0 {
			t.Fatalf("public command menu was not cleared: %v", public)
		}
		scope := admin["scope"].(map[string]interface{})
		if scope["type"] != "chat" || scope["chat_id"] != float64(42) {
			t.Fatalf("unexpected admin menu scope: %v", scope)
		}
		var commands []string
		for _, command := range admin["commands"].([]interface{}) {
			commands = append(commands, command.(map[string]interface{})["command"].(string))
		}
		if !reflect.DeepEqual(commands, []string{"panel", "list", "notify", "cancel"}) {
			t.Fatalf("unexpected commands: %v", commands)
		}
	})
}

func TestTelegramDispatchRequiresPrivateAdminForMessagesAndCallbacks(t *testing.T) {
	const adminID = 42
	clearAnyTelegramWizard()
	t.Cleanup(clearAnyTelegramWizard)
	t.Cleanup(resetTelegramCallbackRefsForTest)
	ref := telegramSensitiveCallback("panel_main")
	withTelegramRecorder(t, func(recorder *telegramRecorderTransport) {
		for _, attempt := range []struct {
			actor, chat int64
			kind        string
		}{
			{7, 7, "private"}, {7, adminID, "private"}, {adminID, -100, "group"},
			{adminID, adminID, "group"}, {0, adminID, "private"},
		} {
			processTelegramUpdate("token", adminID, telegramUpdate{Message: &telegramMessage{
				From: telegramUser{ID: attempt.actor},
				Chat: telegramChat{ID: attempt.chat, Type: attempt.kind},
				Text: "/start",
			}}, nil)
		}
		for _, button := range []string{ref, "cabinet_profile", "support_menu"} {
			processTelegramUpdate("token", adminID, telegramUpdate{Callback: &telegramCallback{
				ID: "callback", From: telegramUser{ID: 7}, Data: button,
				Message: &telegramMessage{ID: 10, Chat: telegramChat{ID: 7, Type: "private"}},
			}}, nil)
		}
		if len(recorder.requests) != 3 {
			t.Fatal("unauthorized updates should only acknowledge callback buttons")
		}
		for _, request := range recorder.requests {
			if !strings.HasSuffix(request.URL, "/answerCallbackQuery") {
				t.Fatalf("unauthorized update sent %s", request.URL)
			}
		}
		if _, ok := resolveTelegramCallback(ref); !ok {
			t.Fatal("unauthorized callback consumed an admin action")
		}
		processTelegramUpdate("token", adminID, telegramUpdate{Message: &telegramMessage{
			From: telegramUser{ID: adminID}, Chat: telegramChat{ID: adminID, Type: "private"}, Text: "/start",
		}}, nil)
		if recorder.requestCount() != 4 {
			t.Fatal("expected one admin menu response")
		}
		rows := recorder.requests[3].Body["reply_markup"].(map[string]interface{})["inline_keyboard"].([]interface{})
		var sections []string
		for _, row := range rows {
			for _, button := range row.([]interface{}) {
				sections = append(sections, button.(map[string]interface{})["callback_data"].(string))
			}
		}
		if !reflect.DeepEqual(sections, []string{"panel_subs", "panel_devices", "panel_alerts", "panel_server"}) {
			t.Fatalf("unexpected panel sections: %v", sections)
		}
	})
}

func TestTelegramSubscriptionCreationUsesDefaultsAndIgnoresARepeatedPlanButton(t *testing.T) {
	const adminID = 42
	previousPublicIP := publicIP
	publicIP = "192.0.2.1"
	t.Cleanup(func() { publicIP = previousPublicIP })
	t.Cleanup(clearAnyTelegramWizard)
	t.Cleanup(resetTelegramCallbackRefsForTest)
	database := notificationTestDatabase()
	withTestDB(t, database, func() {
		withTelegramRecorder(t, func(recorder *telegramRecorderTransport) {
			tap := func(data string) {
				processTelegramUpdate("token", adminID, telegramUpdate{Callback: &telegramCallback{
					ID: "callback", From: telegramUser{ID: adminID}, Data: data,
					Message: &telegramMessage{ID: 10, Chat: telegramChat{ID: adminID, Type: "private"}},
				}}, nil)
			}
			tap("subs_new")
			handleTelegramAdminMessage("token", adminID, "Телефон", nil)
			handleTelegramAdminMessage("token", adminID, "2", nil)
			draft := tgState.SubscriptionDraftID
			tap("plan_create_old_month")
			if len(database.Passwords) != 1 || draft == "" || draft != tgState.SubscriptionDraftID {
				t.Fatal("stale button changed the active draft")
			}
			before := recorder.requestCount()
			button := "plan_create_" + draft + "_month"
			tap(button)
			if recorder.requestCount() != before+2 || !strings.Contains(recorder.lastText(), "wdtt://192.0.2.1:56000:56001:9000:") {
				t.Fatal("subscription was not created with its import link")
			}
			tap(button)
			if len(database.Passwords) != 2 {
				t.Fatalf("expected one new subscription, got %d", len(database.Passwords)-1)
			}
			for password, entry := range database.Passwords {
				if password != "client-secret" {
					t.Cleanup(func() { serverWrapKeys.RemovePassword(password) })
					if entry.Label != "Телефон" || entry.MaxDevices != 2 || entry.Ports != "56000,56001,9000" {
						t.Fatalf("unexpected subscription: %+v", entry)
					}
				}
			}
		})
	})
}

func TestLegacyTelegramCheckoutClosesButPreviouslyPaidOrderSettles(t *testing.T) {
	database := notificationTestDatabase()
	database.Passwords["client-secret"].ExpiresAt = time.Now().Add(24 * time.Hour).Unix()
	database.Users["user@example.com"] = &UserAccount{
		Email: "user@example.com", TelegramID: 7, SubscriptionID: "client-secret",
	}
	database.Orders["order"] = &Order{
		ID: "order", Email: "user@example.com", Type: "renew", Plan: "week", Devices: 1,
		Price: 100, Status: "pending", PaymentMethod: orderPaymentMethodTelegram,
	}
	withTestDB(t, database, func() {
		withTelegramRecorder(t, func(recorder *telegramRecorderTransport) {
			processTelegramUpdate("token", 42, telegramUpdate{
				PreCheckoutQuery: &telegramPreCheckoutQueryPayload{ID: "old-invoice"},
			}, nil)
			if recorder.requestCount() != 1 || recorder.requests[0].Body["ok"] != false {
				t.Fatal("new checkout was not rejected")
			}
			payment := &telegramSuccessfulPaymentPayload{
				InvoicePayload: "order", TotalAmount: 10000, Currency: "RUB", TelegramPaymentChargeID: "charged",
			}
			settleLegacyTelegramPayment("token", 42, 8, payment)
			if database.Orders["order"].Status != "pending" || recorder.requests[1].Body["chat_id"] != float64(42) {
				t.Fatal("unmatched payment was not restricted to an admin alert")
			}
			settleLegacyTelegramPayment("token", 42, 7, payment)
			if database.Orders["order"].Status != "paid" || recorder.requestCount() != 2 {
				t.Fatal("previously accepted payment did not settle silently")
			}
			expiry := database.Passwords["client-secret"].ExpiresAt
			settleLegacyTelegramPayment("token", 42, 7, payment)
			if database.Passwords["client-secret"].ExpiresAt != expiry {
				t.Fatal("repeated payment extended the subscription again")
			}
		})
	})
}

func TestLegacySupportHistoryIsPreservedByDatabaseSnapshot(t *testing.T) {
	database := notificationTestDatabase()
	database.SupportTickets = json.RawMessage(`{"old":{"messages":[{"text":"history"}]}}`)
	withTestDB(t, database, func() {
		dbMutex.Lock()
		snapshot := cloneDatabaseLocked()
		dbMutex.Unlock()
		if string(snapshot.SupportTickets) != string(database.SupportTickets) {
			t.Fatal("database snapshot lost the archived support history")
		}
	})
}
