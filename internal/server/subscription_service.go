package server

import (
	"errors"
	"fmt"
	"log"
	"strings"
	"time"
)

const (
	minSubscriptionDeviceLimit = 1
	maxSubscriptionDeviceLimit = 10
)

func validateSubscriptionDeviceLimit(limit int) error {
	if limit < minSubscriptionDeviceLimit || limit > maxSubscriptionDeviceLimit {
		return fmt.Errorf("device limit must be between %d and %d", minSubscriptionDeviceLimit, maxSubscriptionDeviceLimit)
	}
	return nil
}

func createSubscription(email, plan string, devices int) (string, error) {
	expires := time.Now()

	switch plan {

	case "week":
		expires = expires.AddDate(0, 0, 7)

	case "month":
		expires = expires.AddDate(0, 0, 30)

	case "3months":
		expires = expires.AddDate(0, 0, 90)

	default:
		return "", errors.New("unknown plan")
	}

	dbMutex.Lock()

	password := generatePassword()
	for {
		if _, ok := db.Passwords[password]; !ok {
			break
		}
		password = generatePassword()
	}

	entry := &PasswordEntry{
		Label:      email,
		MaxDevices: devices,
		ExpiresAt:  expires.Unix(),
		Ports:      "56000,56001,9000",
		VkHash:     strings.Join(db.VKHashes, ","),
	}

	log.Printf("[SUBSCRIPTION] Create requested: vk_hashes=%d", len(db.VKHashes))

	db.Passwords[password] = entry
	saveDBLocked()
	dbMutex.Unlock()

	if err := serverWrapKeys.AddPassword(password); err != nil {
		dbMutex.Lock()
		if current := db.Passwords[password]; current == entry {
			delete(db.Passwords, password)
			saveDBLocked()
		}
		dbMutex.Unlock()
		return "", err
	}

	// Activation is real only after the credential was installed into the
	// running transport. Recording it earlier could notify about a rolled-back
	// PasswordEntry when AddPassword fails.
	dbMutex.Lock()
	if current := db.Passwords[password]; current == entry {
		recordSubscriptionTransitionLocked(password, subscriptionState{}, snapshotSubscriptionState(entry), time.Now())
		saveDBLocked()
	}
	dbMutex.Unlock()

	return password, nil
}

func rollbackCreatedSubscription(password string) {
	if password == "" {
		return
	}

	dbMutex.Lock()
	delete(db.Passwords, password)
	saveDBLocked()
	dbMutex.Unlock()

	serverWrapKeys.RemovePassword(password)
}

func extendSubscription(user *UserAccount, days int64) error {

	if user.SubscriptionID == "" {
		return errors.New("subscription not linked")
	}

	entry, ok := db.Passwords[user.SubscriptionID]
	if !ok || entry == nil {
		return errors.New("subscription not found")
	}
	previous := snapshotSubscriptionState(entry)

	base := time.Now()

	if entry.ExpiresAt > base.Unix() {
		base = time.Unix(entry.ExpiresAt, 0)
	}

	entry.ExpiresAt = base.AddDate(0, 0, int(days)).Unix()

	user.SubscriptionExpires = entry.ExpiresAt
	user.SubscriptionStatus = "active"

	syncUserSubscription(user)
	recordSubscriptionTransitionLocked(user.SubscriptionID, previous, snapshotSubscriptionState(entry), time.Now())

	saveDBLocked()

	return nil
}

func changeSubscriptionPlan(user *UserAccount, plan string) error {

	if user.SubscriptionID == "" {
		return errors.New("subscription not linked")
	}

	user.SubscriptionPlan = plan

	saveDBLocked()

	return nil
}

func changeSubscriptionDeviceLimit(subscriptionID string, limit int) error {
	if err := validateSubscriptionDeviceLimit(limit); err != nil {
		return err
	}

	if subscriptionID == "" {
		return errors.New("subscription id required")
	}

	entry, ok := db.Passwords[subscriptionID]
	if !ok || entry == nil {
		return errors.New("subscription not found")
	}
	previous := snapshotSubscriptionState(entry)

	entry.MaxDevices = limit
	if user, linked := findUserBySubscriptionID(subscriptionID); linked && user != nil {
		user.DeviceLimit = limit
	}

	recordSubscriptionTransitionLocked(subscriptionID, previous, snapshotSubscriptionState(entry), time.Now())

	saveDBLocked()

	return nil
}

func blockSubscription(user *UserAccount) error {

	if user.SubscriptionID == "" {
		return errors.New("subscription not linked")
	}

	entry := db.Passwords[user.SubscriptionID]
	if entry == nil {
		return errors.New("subscription not found")
	}
	previous := snapshotSubscriptionState(entry)

	entry.IsDeactivated = true
	user.SubscriptionStatus = "blocked"
	recordSubscriptionTransitionLocked(user.SubscriptionID, previous, snapshotSubscriptionState(entry), time.Now())

	saveDBLocked()

	return nil
}

func unblockSubscription(user *UserAccount) error {

	if user.SubscriptionID == "" {
		return errors.New("subscription not linked")
	}

	entry := db.Passwords[user.SubscriptionID]
	if entry == nil {
		return errors.New("subscription not found")
	}
	previous := snapshotSubscriptionState(entry)

	entry.IsDeactivated = false
	if entry.ExpiresAt > time.Now().Unix() {
		user.SubscriptionStatus = "active"
	} else {
		user.SubscriptionStatus = "expired"
	}
	recordSubscriptionTransitionLocked(user.SubscriptionID, previous, snapshotSubscriptionState(entry), time.Now())

	saveDBLocked()

	return nil
}

func resetSubscriptionDevices(user *UserAccount) ([]*ClientDevice, error) {
	if user.SubscriptionID == "" {
		return nil, errors.New("subscription not linked")
	}

	pass, ok := db.Passwords[user.SubscriptionID]
	if !ok || pass == nil {
		return nil, errors.New("subscription not found")
	}

	removed := unbindDevices(pass, "")
	purgeRemovedDeviceStatsLocked(removed)
	saveDBLocked()

	return normalizeRemovedDevices(removed), nil
}

func resetSubscriptionTraffic(user *UserAccount) error {

	if user.SubscriptionID == "" {
		return errors.New("subscription not linked")
	}

	pass, ok := db.Passwords[user.SubscriptionID]
	if !ok || pass == nil {
		return errors.New("subscription not found")
	}

	pass.DownBytes = 0
	pass.UpBytes = 0

	saveDBLocked()

	return nil
}

func resetSubscriptionVKHash(user *UserAccount) error {

	if user.SubscriptionID == "" {
		return errors.New("subscription not linked")
	}

	pass, ok := db.Passwords[user.SubscriptionID]
	if !ok || pass == nil {
		return errors.New("subscription not found")
	}

	pass.VkHash = ""

	saveDBLocked()

	return nil
}

func deleteUserAccount(user *UserAccount) ([]*ClientDevice, string, error) {
	if user == nil {
		return nil, "", errors.New("user not found")
	}

	removed := []*ClientDevice{}
	removedPassword := ""

	if pass, ok := db.Passwords[user.SubscriptionID]; ok && pass != nil {
		removed = unbindDevices(pass, "")
		purgeRemovedDeviceStatsLocked(removed)
		delete(db.Passwords, user.SubscriptionID)
		removedPassword = user.SubscriptionID
	}

	for id, order := range db.Orders {
		if order == nil {
			continue
		}

		if order.Email == user.Email {
			delete(db.Orders, id)
		}
	}

	delete(db.Users, user.Email)

	saveDBLocked()

	return normalizeRemovedDevices(removed), removedPassword, nil
}
