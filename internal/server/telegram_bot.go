package server

import (
	"encoding/json"
	"errors"
	"fmt"
	"log"
	"net/http"
	"net/url"
	"strconv"
	"strings"
	"time"

	"golang.zx2c4.com/wireguard/device"
)

type telegramUser struct {
	ID int64 `json:"id"`
}

type telegramChat struct {
	ID   int64  `json:"id"`
	Type string `json:"type"`
}

type telegramMessage struct {
	ID                int                               `json:"message_id"`
	From              telegramUser                      `json:"from"`
	Chat              telegramChat                      `json:"chat"`
	Text              string                            `json:"text"`
	SuccessfulPayment *telegramSuccessfulPaymentPayload `json:"successful_payment"`
}

type telegramCallback struct {
	ID      string           `json:"id"`
	From    telegramUser     `json:"from"`
	Message *telegramMessage `json:"message"`
	Data    string           `json:"data"`
}

type telegramUpdate struct {
	ID               int                              `json:"update_id"`
	Message          *telegramMessage                 `json:"message"`
	Callback         *telegramCallback                `json:"callback_query"`
	PreCheckoutQuery *telegramPreCheckoutQueryPayload `json:"pre_checkout_query"`
}

type telegramBotCommand struct {
	Command     string `json:"command"`
	Description string `json:"description"`
}

func installTelegramAdminCommands(token string, adminID int64) error {
	endpoint := fmt.Sprintf("https://api.telegram.org/bot%s/setMyCommands", token)
	set := func(scope map[string]interface{}, commands []telegramBotCommand) error {
		resp, err := postTelegramJSON(endpoint, map[string]interface{}{"scope": scope, "commands": commands})
		if err != nil {
			return err
		}
		defer resp.Body.Close()
		var result struct {
			OK bool `json:"ok"`
		}
		if resp.StatusCode != http.StatusOK || json.NewDecoder(resp.Body).Decode(&result) != nil || !result.OK {
			return fmt.Errorf("Telegram отклонил обновление списка команд (%s)", scope["type"])
		}
		return nil
	}

	// Replace the previous public command menu and set a menu for the admin chat.
	publicErr := set(map[string]interface{}{"type": "default"}, []telegramBotCommand{})
	adminErr := set(map[string]interface{}{"type": "chat", "chat_id": adminID}, []telegramBotCommand{
		{"panel", "Панель администратора"},
		{"list", "Подписки"},
		{"notify", "Новое уведомление"},
		{"cancel", "Отменить действие"},
	})
	return errors.Join(publicErr, adminErr)
}

func botLoop(token, adminIDstr string, wgDev *device.Device) {
	adminID, err := strconv.ParseInt(adminIDstr, 10, 64)
	if token == "" || err != nil || adminID <= 0 {
		return
	}
	botTokenGlobal, botAdminIDGlobal = token, adminID
	go func() {
		if err := installTelegramAdminCommands(token, adminID); err != nil {
			log.Printf("[BOT] %v", err)
		}
	}()

	client := &http.Client{Timeout: 65 * time.Second}
	allowed := url.QueryEscape(`["message","callback_query","pre_checkout_query"]`)
	offset := 0
	for {
		endpoint := fmt.Sprintf("https://api.telegram.org/bot%s/getUpdates?timeout=60&offset=%d&allowed_updates=%s", token, offset, allowed)
		resp, err := client.Get(endpoint)
		if err != nil {
			time.Sleep(2 * time.Second)
			continue
		}
		var response struct {
			OK     bool             `json:"ok"`
			Result []telegramUpdate `json:"result"`
		}
		err = json.NewDecoder(resp.Body).Decode(&response)
		resp.Body.Close()
		if err != nil || resp.StatusCode != http.StatusOK || !response.OK {
			time.Sleep(2 * time.Second)
			continue
		}
		for _, update := range response.Result {
			processTelegramUpdate(token, adminID, update, wgDev)
			offset = update.ID + 1
		}
	}
}

func processTelegramUpdate(token string, adminID int64, update telegramUpdate, wgDev *device.Device) {
	if update.PreCheckoutQuery != nil {
		rejectLegacyTelegramCheckout(token, update.PreCheckoutQuery)
		return
	}
	if callback := update.Callback; callback != nil {
		answerCallback(token, callback.ID)
		message := callback.Message
		if message == nil || message.Chat.Type != "private" || !isAuthorizedAdminCallback(adminID, callback.From.ID, message.Chat.ID) {
			return
		}
		data, ok := consumeTelegramCallback(callback.Data)
		if !ok {
			showStaleAdminCallback(token, adminID, message.ID)
			return
		}
		if !handleCallback(token, adminID, data, message.ID, message.Text, wgDev) &&
			!handleAdminUserCardCallback(token, adminID, data, message.ID, wgDev) {
			handleSubscriptionCallback(token, adminID, data, message.ID, wgDev)
		}
		return
	}
	message := update.Message
	if message == nil || message.Chat.Type != "private" {
		return
	}
	if message.SuccessfulPayment != nil {
		if message.From.ID > 0 && message.From.ID == message.Chat.ID {
			settleLegacyTelegramPayment(token, adminID, message.From.ID, message.SuccessfulPayment)
		}
		return
	}
	if !isAuthorizedAdminCallback(adminID, message.From.ID, message.Chat.ID) {
		return
	}
	if text := strings.TrimSpace(message.Text); text != "" {
		handleTelegramAdminMessage(token, adminID, text, wgDev)
	}
}
