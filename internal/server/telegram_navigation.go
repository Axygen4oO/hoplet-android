package server

import (
	"fmt"
	"sort"
	"strconv"
	"strings"
	"time"

	"golang.zx2c4.com/wireguard/device"
)

const telegramListPageSize = 8

func telegramNavRow(back string) []map[string]interface{} {
	if back == "panel_main" {
		return []map[string]interface{}{telegramButton("Главная", "panel_main")}
	}
	return []map[string]interface{}{
		{"text": "⬅️ Назад", "callback_data": back},
		{"text": "🏠 Главная", "callback_data": "panel_main"},
	}
}

func telegramPage(data string) int {
	page, err := strconv.Atoi(data)
	if err != nil || page < 0 {
		return 0
	}
	return page
}

func clampTelegramPage(page, count int) (int, int) {
	if page < 0 {
		page = 0
	}
	pages := (count + telegramListPageSize - 1) / telegramListPageSize
	if pages < 1 {
		pages = 1
	}
	if page >= pages {
		page = pages - 1
	}
	return page, pages
}

func showUsersPanel(token string, adminID int64, messageID int) {
	keyboard := [][]map[string]interface{}{
		{{"text": "📋 Список", "callback_data": "users_page_0"}, {"text": "⏳ Истекают", "callback_data": "users_expiring_0"}},
		{{"text": "❌ Истекшие", "callback_data": "users_expired_0"}, {"text": "🚫 Заблокированные", "callback_data": "users_blocked_0"}},
		{{"text": "🔎 Поиск", "callback_data": "users_search"}},
		{{"text": "📊 Статистика", "callback_data": "users_stats"}},
		telegramNavRow("panel_subs"),
	}
	editTelegram(token, adminID, messageID, "Фильтры подписок", map[string]interface{}{"inline_keyboard": keyboard})
}

func resolveAdminUserSearch(query string) (string, bool) {
	query = strings.TrimSpace(query)
	if query == "" {
		return "", false
	}
	dbMutex.Lock()
	defer dbMutex.Unlock()

	for email, user := range db.Users {
		if user == nil || user.SubscriptionID == "" || db.Passwords[user.SubscriptionID] == nil {
			continue
		}
		if strings.EqualFold(query, strings.TrimSpace(email)) || strings.EqualFold(query, strings.TrimSpace(user.Email)) {
			return user.SubscriptionID, true
		}
	}

	usersBySubscription := telegramUsersBySubscriptionLocked()
	for subscriptionID, entry := range db.Passwords {
		if entry == nil {
			continue
		}
		user := usersBySubscription[subscriptionID]
		if strings.EqualFold(query, strings.TrimSpace(entry.Label)) || query == subscriptionID {
			return subscriptionID, true
		}
		if user != nil && (strings.EqualFold(query, strings.TrimSpace(user.Email)) ||
			(user.TelegramID != 0 && query == strconv.FormatInt(user.TelegramID, 10))) {
			return subscriptionID, true
		}
	}
	return "", false
}

type telegramUserRow struct {
	name, email, subscriptionID, status string
	expiresAt                           int64
}

func telegramUsersBySubscriptionLocked() map[string]*UserAccount {
	users := make(map[string]*UserAccount, len(db.Users))
	for _, user := range db.Users {
		if user == nil || user.SubscriptionID == "" {
			continue
		}
		users[user.SubscriptionID] = user
	}
	return users
}

func snapshotTelegramUsers(filter string) []telegramUserRow {
	now := time.Now().Unix()
	dbMutex.Lock()
	rows := make([]telegramUserRow, 0, len(db.Passwords))
	usersBySubscription := telegramUsersBySubscriptionLocked()
	for subscriptionID, entry := range db.Passwords {
		if entry == nil {
			continue
		}

		user := usersBySubscription[subscriptionID]
		email := ""
		status := "active"
		expires := entry.ExpiresAt
		if user != nil {
			email = strings.TrimSpace(user.Email)
			if userStatus := strings.ToLower(strings.TrimSpace(user.SubscriptionStatus)); userStatus != "" {
				status = userStatus
			}
			if expires == 0 {
				expires = user.SubscriptionExpires
			}
		}
		if entry.IsDeactivated || status == "blocked" {
			status = "blocked"
		} else if expires > 0 && expires < now {
			status = "expired"
		}

		rows = append(rows, telegramUserRow{
			name:           passwordEntryLabel(entry, subscriptionID, 0),
			email:          email,
			subscriptionID: subscriptionID,
			status:         status,
			expiresAt:      expires,
		})
	}
	dbMutex.Unlock()
	sort.Slice(rows, func(i, j int) bool {
		left := strings.ToLower(strings.TrimSpace(rows[i].name))
		right := strings.ToLower(strings.TrimSpace(rows[j].name))
		if left == right {
			return rows[i].subscriptionID < rows[j].subscriptionID
		}
		return left < right
	})

	if filter == "all" || filter == "" {
		return rows
	}
	limit := time.Unix(now, 0).Add(7 * 24 * time.Hour).Unix()
	filtered := make([]telegramUserRow, 0, len(rows))
	for _, row := range rows {
		include := false
		switch filter {
		case "expiring":
			include = row.status != "blocked" && row.expiresAt >= now && row.expiresAt <= limit
		case "expired":
			include = row.expiresAt > 0 && row.expiresAt < now
		case "blocked":
			include = row.status == "blocked"
		}
		if include {
			filtered = append(filtered, row)
		}
	}
	return filtered
}

func paginateTelegramUsers(rows []telegramUserRow, page int) ([]telegramUserRow, int, int) {
	page, pages := clampTelegramPage(page, len(rows))
	start := page * telegramListPageSize
	end := start + telegramListPageSize
	if end > len(rows) {
		end = len(rows)
	}
	return rows[start:end], page, pages
}

func showUsersList(token string, adminID int64, messageID int, filter string, page int) {
	rows := snapshotTelegramUsers(filter)
	pageRows, page, pages := paginateTelegramUsers(rows, page)

	name := map[string]string{"all": "Список", "expiring": "Истекают", "expired": "Истекшие", "blocked": "Заблокированные"}[filter]
	var text strings.Builder
	fmt.Fprintf(&text, "👥 *%s*\n\n", name)
	keyboard := [][]map[string]interface{}{}
	if len(rows) == 0 {
		text.WriteString("Пользователи не найдены.")
	}
	for _, row := range pageRows {
		status := row.status
		if status == "" {
			status = "inactive"
		}
		fmt.Fprintf(&text, "• %s", adminTelegramMarkdownEscape(row.name))
		if row.email != "" && !strings.EqualFold(row.email, row.name) {
			fmt.Fprintf(&text, " (%s)", adminTelegramMarkdownEscape(row.email))
		}
		fmt.Fprintf(&text, " — %s\n", adminTelegramMarkdownEscape(status))
		callback := "users_page_" + strconv.Itoa(page)
		if row.subscriptionID != "" {
			callback = telegramSensitiveCallback("usercard_" + row.subscriptionID)
		}
		keyboard = append(keyboard, []map[string]interface{}{{"text": "👤 " + row.name, "callback_data": callback}})
	}
	prefix := map[string]string{"all": "users_page_", "expiring": "users_expiring_", "expired": "users_expired_", "blocked": "users_blocked_"}[filter]
	pageRow := []map[string]interface{}{}
	if page > 0 {
		pageRow = append(pageRow, map[string]interface{}{"text": "⬅️", "callback_data": prefix + strconv.Itoa(page-1)})
	}
	pageRow = append(pageRow, map[string]interface{}{"text": fmt.Sprintf("%d/%d", page+1, pages), "callback_data": prefix + strconv.Itoa(page)})
	if page+1 < pages {
		pageRow = append(pageRow, map[string]interface{}{"text": "➡️", "callback_data": prefix + strconv.Itoa(page+1)})
	}
	keyboard = append(keyboard, pageRow, telegramNavRow("panel_users"))
	if messageID > 0 {
		editTelegram(token, adminID, messageID, text.String(), telegramKeyboard(keyboard...))
	} else {
		sendTelegram(token, adminID, text.String(), telegramKeyboard(keyboard...))
	}
}

func showUsersStats(token string, adminID int64, messageID int) {
	all := snapshotTelegramUsers("all")
	expiring := len(snapshotTelegramUsers("expiring"))
	expired := len(snapshotTelegramUsers("expired"))
	blocked := len(snapshotTelegramUsers("blocked"))
	text := fmt.Sprintf("📊 *Статистика пользователей*\n\n👥 Всего: *%d*\n⏳ Истекают за 7 дней: *%d*\n❌ Истекшие: *%d*\n🚫 Заблокированные: *%d*", len(all), expiring, expired, blocked)
	editTelegram(token, adminID, messageID, text, map[string]interface{}{"inline_keyboard": [][]map[string]interface{}{telegramNavRow("panel_users")}})
}

type telegramDeviceRow struct {
	id, name, ip, owner string
	up, down            int64
	online              bool
}

func snapshotTelegramDevices() []telegramDeviceRow {
	dbMutex.Lock()
	rows := make([]telegramDeviceRow, 0, len(db.Devices))
	for id, dev := range db.Devices {
		if dev == nil {
			continue
		}
		owner := "Неизвестно"
		for pass, entry := range db.Passwords {
			if entry == nil {
				continue
			}
			matched := entry.DeviceID == id
			for _, deviceID := range entry.DeviceIDs {
				if deviceID == id {
					matched = true
					break
				}
			}
			if matched {
				owner = passwordEntryLabel(entry, pass, 0)
				break
			}
		}
		rows = append(rows, telegramDeviceRow{id: id, name: dev.DeviceName, ip: dev.IP, owner: owner, up: dev.UpBytes, down: dev.DownBytes})
	}
	dbMutex.Unlock()
	activeDevicesMu.Lock()
	for i := range rows {
		rows[i].online = activeDevices[rows[i].id] > 0
	}
	activeDevicesMu.Unlock()
	sort.Slice(rows, func(i, j int) bool { return rows[i].owner < rows[j].owner })
	return rows
}

func showDevicesPage(token string, adminID int64, messageID, page int) {
	rows := snapshotTelegramDevices()
	page, pages := clampTelegramPage(page, len(rows))
	start, end := page*telegramListPageSize, (page+1)*telegramListPageSize
	if end > len(rows) {
		end = len(rows)
	}
	var text strings.Builder
	text.WriteString("📱 *Устройства*\n\n")
	keyboard := [][]map[string]interface{}{}
	if len(rows) == 0 {
		text.WriteString("Устройства отсутствуют.")
	}
	for _, row := range rows[start:end] {
		state := "⚪️ офлайн"
		if row.online {
			state = "🟢 онлайн"
		}
		name := row.name
		if name == "" {
			name = shortPushID(row.id)
		}
		fmt.Fprintf(&text, "📱 *%s* · %s\n👤 %s\n🌐 `%s`\n⬆️ %.1f МБ · ⬇️ %.1f МБ\n\n", adminTelegramMarkdownEscape(name), state, adminTelegramMarkdownEscape(row.owner), row.ip, float64(row.up)/1048576, float64(row.down)/1048576)
		keyboard = append(keyboard, []map[string]interface{}{{"text": "🗑 " + row.owner, "callback_data": telegramSensitiveCallback("device_confirm_delete_" + row.id)}})
	}
	pageRow := []map[string]interface{}{}
	if page > 0 {
		pageRow = append(pageRow, map[string]interface{}{"text": "⬅️", "callback_data": fmt.Sprintf("devices_page_%d", page-1)})
	}
	pageRow = append(pageRow, map[string]interface{}{"text": fmt.Sprintf("%d/%d", page+1, pages), "callback_data": fmt.Sprintf("devices_page_%d", page)})
	if page+1 < pages {
		pageRow = append(pageRow, map[string]interface{}{"text": "➡️", "callback_data": fmt.Sprintf("devices_page_%d", page+1)})
	}
	keyboard = append(keyboard, pageRow, []map[string]interface{}{{"text": "🔄 Обновить", "callback_data": fmt.Sprintf("devices_page_%d", page)}}, telegramNavRow("panel_main"))
	editTelegram(token, adminID, messageID, text.String(), map[string]interface{}{"inline_keyboard": keyboard})
}

func handleDeviceAdminCallback(token string, adminID int64, data string, messageID int, wgDev *device.Device) bool {
	if strings.HasPrefix(data, "device_confirm_delete_") {
		id := strings.TrimPrefix(data, "device_confirm_delete_")
		editTelegram(token, adminID, messageID, "⚠️ *Удалить устройство?*\n\nУстройство будет отвязано от подписки и потеряет доступ.", map[string]interface{}{"inline_keyboard": [][]map[string]interface{}{
			{{"text": "🗑 Да, удалить", "callback_data": telegramSensitiveCallback("device_do_delete_" + id)}},
			{{"text": "❌ Отмена", "callback_data": "devices_page_0"}},
		}})
		return true
	}
	if strings.HasPrefix(data, "device_do_delete_") {
		id := strings.TrimPrefix(data, "device_do_delete_")
		dbMutex.Lock()
		dev := db.Devices[id]
		if dev != nil {
			delete(db.Devices, id)
			for _, entry := range db.Passwords {
				if entry == nil {
					continue
				}
				if entry.DeviceID == id {
					entry.DeviceID = ""
				}
				ids := entry.DeviceIDs[:0]
				for _, candidate := range entry.DeviceIDs {
					if candidate != id {
						ids = append(ids, candidate)
					}
				}
				entry.DeviceIDs = ids
			}
			purgeRemovedDeviceStatsLocked([]*ClientDevice{dev})
			saveDBLocked()
		}
		dbMutex.Unlock()
		if dev != nil {
			applyRemovedDeviceRuntimeState(wgDev, []*ClientDevice{dev})
		}
		showDevicesPage(token, adminID, messageID, 0)
		return true
	}
	return false
}
