package server

import (
	"errors"
	"log"
)

var errOrderRequiresSubscriptionCreation = errors.New("order requires subscription creation")

func createOrExtendOrderSubscriptionLocked(user *UserAccount, order *Order, createdPassword string) (string, error) {
	if user.SubscriptionID == "" {
		if createdPassword == "" {
			return "", errOrderRequiresSubscriptionCreation
		}
		return createdPassword, nil
	}

	if entry, ok := db.Passwords[user.SubscriptionID]; !ok || entry == nil {
		if createdPassword == "" {
			return "", errOrderRequiresSubscriptionCreation
		}
		return createdPassword, nil
	}

	return CreateOrExtendSiteSubscription(user, order)
}

func finalizeOrderPaymentLocked(order *Order, paymentMethod, paymentID, telegramChargeID, createdPassword string) (*UserAccount, bool, error) {
	if order == nil {
		return nil, false, errors.New("order not found")
	}

	user, ok := db.Users[order.Email]
	if !ok || user == nil {
		return nil, false, errors.New("user not found")
	}

	if order.Status == "paid" {
		return user, true, nil
	}

	if order.Status != "pending" {
		return nil, false, errors.New("order is not pending")
	}

	password, err := createOrExtendOrderSubscriptionLocked(user, order, createdPassword)
	if err != nil {
		return nil, false, err
	}

	user.SubscriptionStatus = "active"
	user.SubscriptionPlan = order.Plan
	user.DeviceLimit = order.Devices

	entry := db.Passwords[password]
	if entry != nil {
		user.SubscriptionExpires = entry.ExpiresAt
	}

	user.SubscriptionID = password

	order.Status = "paid"
	if paymentMethod != "" {
		order.PaymentMethod = paymentMethod
	}
	if paymentID != "" {
		order.PaymentID = paymentID
	}
	if telegramChargeID != "" {
		order.TelegramPaymentChargeID = telegramChargeID
	}
	order.PaymentURL = ""

	return user, false, nil
}

func ActivateOrder(paymentID string) {
	log.Println("[PAYMENT] ActivateOrder:", paymentID)

	var createdPassword string

retry:
	dbMutex.Lock()

	for _, order := range db.Orders {
		if order.PaymentID != paymentID {
			continue
		}
		user, _, err := finalizeOrderPaymentLocked(
			order,
			orderPaymentMethodYooKassa,
			paymentID,
			"",
			createdPassword,
		)
		if errors.Is(err, errOrderRequiresSubscriptionCreation) {
			email := order.Email
			plan := order.Plan
			devices := order.Devices
			dbMutex.Unlock()

			createdPassword, err = createSubscription(email, plan, devices)
			if err != nil {
				log.Println("[PAYMENT] create subscription:", err)
				return
			}

			goto retry
		}

		createdPasswordLinked := createdPassword != "" &&
			user != nil &&
			user.SubscriptionID == createdPassword

		if err != nil {
			saveDBLocked()
			dbMutex.Unlock()
			if createdPassword != "" && !createdPasswordLinked {
				rollbackCreatedSubscription(createdPassword)
			}
			return
		}

		saveDBLocked()
		dbMutex.Unlock()
		if createdPassword != "" && !createdPasswordLinked {
			rollbackCreatedSubscription(createdPassword)
		}

		return
	}

	dbMutex.Unlock()
	if createdPassword != "" {
		rollbackCreatedSubscription(createdPassword)
	}
}
