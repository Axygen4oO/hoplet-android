package server

import (
	"fmt"
	"strings"
)

type telegramSuccessfulPaymentPayload struct {
	Currency                string `json:"currency"`
	TotalAmount             int    `json:"total_amount"`
	InvoicePayload          string `json:"invoice_payload"`
	TelegramPaymentChargeID string `json:"telegram_payment_charge_id"`
	ProviderPaymentChargeID string `json:"provider_payment_charge_id"`
}

type telegramPreCheckoutQueryPayload struct {
	ID string `json:"id"`
}

func rejectLegacyTelegramCheckout(token string, query *telegramPreCheckoutQueryPayload) {
	if query.ID == "" {
		return
	}
	endpoint := fmt.Sprintf("https://api.telegram.org/bot%s/answerPreCheckoutQuery", token)
	_ = postTelegramJSONAndClose(endpoint, map[string]interface{}{
		"pre_checkout_query_id": query.ID,
		"ok":                    false,
		"error_message":         "Оплата через бота закрыта.",
	})
}

// A successful payment accepted by the previous version can arrive after an update.
func settleLegacyTelegramPayment(token string, adminID, payerID int64, payment *telegramSuccessfulPaymentPayload) {
	orderID := strings.TrimSpace(payment.InvoicePayload)
	dbMutex.Lock()
	order := db.Orders[orderID]
	email := ""
	if order != nil {
		if user := db.Users[order.Email]; user != nil && user.TelegramID == payerID {
			email = order.Email
		}
	}
	dbMutex.Unlock()
	if email != "" && strings.TrimSpace(payment.TelegramPaymentChargeID) != "" {
		_, _, _, err := ConfirmTelegramPaymentForUser(email, TelegramPaymentConfirmRequest{
			Payload:                 orderID,
			Currency:                payment.Currency,
			TotalAmount:             payment.TotalAmount,
			TelegramPaymentChargeID: payment.TelegramPaymentChargeID,
			ProviderPaymentChargeID: payment.ProviderPaymentChargeID,
		})
		if err == nil {
			return
		}
	}
	sendTelegramPlain(token, adminID, fmt.Sprintf("Проверьте ранее принятый платёж Telegram по заказу %q.", orderID), nil)
}
