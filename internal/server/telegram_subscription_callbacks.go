package server

import (
	"fmt"
	"strings"
	"time"

	"golang.zx2c4.com/wireguard/device"
)

func handleSubscriptionCallback(token string, adminID int64, data string, messageID int, wgDev *device.Device) {
	if strings.HasPrefix(data, "viewpass_") {
		// Просмотр деталей пароля
		pass := strings.TrimPrefix(data, "viewpass_")
		dbMutex.Lock()
		entry, exists := db.Passwords[pass]
		if !exists || entry == nil {
			dbMutex.Unlock()
			sendTelegram(token, adminID, "❌ Пароль не найден", nil)
			return
		}
		txt := fmt.Sprintf("👤 *Имя:* %s\n🔑 *Пароль:* `%s`\n", passwordEntryLabel(entry, pass, 0), pass)
		linkPorts := ""
		linkHash := ""
		if entry.VkHash != "" {
			ports := entry.Ports
			if ports == "" {
				ports = "56000,56001,9000"
			}
			linkPorts = ports
			linkHash = entry.VkHash
		}
		if entry.IsDeactivated {
			txt += "🔴 Статус: *ДЕАКТИВИРОВАН*\n"
		} else {
			txt += "🟢 Статус: *АКТИВЕН*\n"
		}

		if entry.ExpiresAt > 0 {
			expireTime := time.Unix(entry.ExpiresAt, 0)
			remaining := time.Until(expireTime)
			if remaining > 0 {
				txt += fmt.Sprintf("⏰ Истекает: %s (через %dd)\n", expireTime.Format("02.01.2006"), int(remaining.Hours()/24))
			} else {
				txt += "⏰ *ИСТЁК* ❌\n"
			}
		} else {
			txt += "⏰ Бессрочный ♾\n"
		}

		txt += fmt.Sprintf("\n📊 *Трафик:*\n• Скачано: %.2f MB\n• Отдано: %.2f MB\n", float64(entry.DownBytes)/(1024*1024), float64(entry.UpBytes)/(1024*1024))

		limit := entry.MaxDevices
		if limit <= 0 {
			limit = 1
		}
		boundCount := len(entry.DeviceIDs)
		if boundCount == 0 && entry.DeviceID != "" {
			boundCount = 1
		}

		txt += fmt.Sprintf("\n📱 *Привязанные устройства* (%d/%d):\n", boundCount, limit)
		hasDevices := false

		// Legacy
		// Legacy
		if entry.DeviceID != "" && len(entry.DeviceIDs) == 0 {
			hasDevices = true
			dev, devExists := db.Devices[entry.DeviceID]
			if devExists {
				name := dev.DeviceName
				if name == "" {
					name = entry.DeviceID
				}

				txt += fmt.Sprintf(
					"• 📱 %s\n  ID: `%s`\n  IP: `%s`\n  📊 ↑%.1f MB / ↓%.1f MB\n",
					name,
					entry.DeviceID,
					dev.IP,
					float64(dev.UpBytes)/(1024*1024),
					float64(dev.DownBytes)/(1024*1024),
				)
			} else {
				txt += fmt.Sprintf("• ID: `%s` (удалено)\n", entry.DeviceID)
			}
		}

		// Array
		// Array
		for i, id := range entry.DeviceIDs {
			hasDevices = true
			dev, devExists := db.Devices[id]
			if devExists {
				name := dev.DeviceName
				if name == "" {
					name = id
				}

				txt += fmt.Sprintf(
					"• [%d] 📱 %s\n  ID: `%s`\n  IP: `%s`\n  📊 ↑%.1f MB / ↓%.1f MB\n",
					i+1,
					name,
					id,
					dev.IP,
					float64(dev.UpBytes)/(1024*1024),
					float64(dev.DownBytes)/(1024*1024),
				)
			} else {
				txt += fmt.Sprintf("• [%d] ID: `%s` (удалено)\n", i+1, id)
			}
		}

		var kb []map[string]interface{}
		kb = append(kb, map[string]interface{}{
			"text":          "📂 Получить .conf файл",
			"callback_data": telegramSensitiveCallback("getfile_" + pass),
		})
		if entry.IsDeactivated {
			kb = append(kb, map[string]interface{}{
				"text":          "✅ Активировать",
				"callback_data": telegramSensitiveCallback("react_" + pass),
			})
		} else {
			kb = append(kb, map[string]interface{}{
				"text":          "⏸ Деактивировать",
				"callback_data": telegramSensitiveCallback("deact_" + pass),
			})
		}
		if !hasDevices {
			txt += "_Ожидает первого подключения..._\n"
		} else {
			kb = append(kb, map[string]interface{}{
				"text":          "🗑 Отвязать ВСЕ устройства",
				"callback_data": telegramSensitiveCallback("unbind_" + pass),
			})
		}

		kb = append(kb, adminDeviceLimitButton(pass))
		if linkedUser, ok := findUserBySubscriptionID(pass); ok && linkedUser != nil {
			kb = append(kb, map[string]interface{}{
				"text":          "👤 Карточка пользователя",
				"callback_data": telegramSensitiveCallback("usercard_" + pass),
			})
		}

		dbMutex.Unlock()

		if linkHash != "" {
			pts := strings.Split(linkPorts, ",")
			srvIP := getPublicIP()
			link := fmt.Sprintf("wdtt://%s:%s:%s:%s:%s:%s", srvIP, pts[0], pts[1], pts[2], pass, linkHash)
			txt += fmt.Sprintf("🔗 *Быстрая ссылка:* `%s`\n", link)
		}

		kb = append(kb, map[string]interface{}{
			"text":          "📅 Управление сроком",
			"callback_data": telegramSensitiveCallback("expiremenu_" + pass),
		})

		kb = append(kb, map[string]interface{}{
			"text":          "🗑 Удалить подписку",
			"callback_data": telegramSensitiveCallback("confirm_delsub_" + pass),
		})

		kb = append(kb, map[string]interface{}{
			"text":          "◀️ Назад к списку",
			"callback_data": "backlist",
		})
		var keyboard [][]map[string]interface{}
		for _, btn := range kb {
			keyboard = append(keyboard, []map[string]interface{}{btn})

		}
		editTelegram(
			token,
			adminID,
			messageID,
			txt,
			map[string]interface{}{
				"inline_keyboard": keyboard,
			},
		)

	} else if strings.HasPrefix(data, "deact_") {
		pass := strings.TrimPrefix(data, "deact_")
		dbMutex.Lock()
		entry, exists := db.Passwords[pass]
		removed := []*ClientDevice{}
		if exists && entry != nil {
			previous := snapshotSubscriptionState(entry)
			entry.IsDeactivated = true
			recordSubscriptionTransitionLocked(pass, previous, snapshotSubscriptionState(entry), time.Now())
			if entry.DeviceID != "" {
				if dev, devExists := db.Devices[entry.DeviceID]; devExists {
					removed = append(removed, dev)
				}
			}
			for _, id := range entry.DeviceIDs {
				if dev, devExists := db.Devices[id]; devExists {
					removed = append(removed, dev)
				}
			}
			purgeRemovedDeviceStatsLocked(removed)
			saveDBLocked()
		}
		dbMutex.Unlock()
		applyRemovedDeviceRuntimeState(wgDev, removed)
		editTelegram(
			token,
			adminID,
			messageID,
			fmt.Sprintf("⏸ Пароль `%s` деактивирован\n\nНажмите кнопку подписки в списке для обновления информации.", pass),
			map[string]interface{}{
				"inline_keyboard": [][]map[string]interface{}{
					{
						{
							"text":          "◀️ Назад к списку",
							"callback_data": "backlist",
						},
					},
				},
			},
		)

	} else if strings.HasPrefix(data, "react_") {
		pass := strings.TrimPrefix(data, "react_")
		dbMutex.Lock()
		entry, exists := db.Passwords[pass]
		restored := []*ClientDevice{}
		if exists && entry != nil {
			previous := snapshotSubscriptionState(entry)
			entry.IsDeactivated = false
			recordSubscriptionTransitionLocked(pass, previous, snapshotSubscriptionState(entry), time.Now())
			restored = collectPasswordDevicesLocked(entry)
			saveDBLocked()
		}
		dbMutex.Unlock()
		for _, dev := range restored {
			upsertPeerInWG(wgDev, dev)
		}
		editTelegram(
			token,
			adminID,
			messageID,
			fmt.Sprintf("✅ Пароль `%s` активирован\n\nНажмите кнопку подписки в списке для обновления информации.", pass),
			map[string]interface{}{
				"inline_keyboard": [][]map[string]interface{}{
					{
						{
							"text":          "◀️ Назад к списку",
							"callback_data": "backlist",
						},
					},
				},
			},
		)

	} else if data == "mainlink" {
		sendTelegram(token, adminID, "🔒 Главный пароль установлен. Его экспорт через Telegram отключён.", nil)

	} else if strings.HasPrefix(data, "getfile_") {
		pass := strings.TrimPrefix(data, "getfile_")

		dbMutex.Lock()
		entry, exists := db.Passwords[pass]

		if !exists || entry == nil {
			dbMutex.Unlock()
			sendTelegram(token, adminID, "❌ Пароль не найден", nil)
		} else {
			label := passwordEntryLabel(entry, pass, 0)
			vkHash := entry.VkHash
			dbMutex.Unlock()

			srvIP := getPublicIP()

			configJSON := fmt.Sprintf(`{
  "name": "%s",
  "peer": "%s",
  "vkHashes": "%s",
  "workersPerHash": 16,
  "listenPort": 9000,
  "directPort": %d,
  "password": "%s"
}`,
				label,
				srvIP,
				vkHash,
				serverDirectPort,
				pass,
			)

			fileName := fmt.Sprintf("qwdtt_%s.conf", pass)
			sendTelegramFile(token, adminID, fileName, []byte(configJSON))
		}

	} else if strings.HasPrefix(data, "unbind_") {
		pass := strings.TrimPrefix(data, "unbind_")
		dbMutex.Lock()
		entry, exists := db.Passwords[pass]
		removed := []*ClientDevice{}
		if exists && entry != nil {
			removed = unbindDevices(entry, "")
			purgeRemovedDeviceStatsLocked(removed)
			saveDBLocked()
		}
		dbMutex.Unlock()
		applyRemovedDeviceRuntimeState(wgDev, removed)
		sendTelegram(token, adminID, fmt.Sprintf("✅ Все устройства отвязаны от пароля `%s`", pass), nil)

	} else if strings.HasPrefix(data, "extend7_") {
		pass := strings.TrimPrefix(data, "extend7_")
		extendPassword(pass, 7)
		sendTelegram(token, adminID,
			fmt.Sprintf("✅ Подписка `%s` продлена на 7 дней", pass),
			nil,
		)

	} else if strings.HasPrefix(data, "extend30_") {
		pass := strings.TrimPrefix(data, "extend30_")
		extendPassword(pass, 30)
		sendTelegram(token, adminID,
			fmt.Sprintf("✅ Подписка `%s` продлена на 30 дней", pass),
			nil,
		)

	} else if strings.HasPrefix(data, "extend90_") {
		pass := strings.TrimPrefix(data, "extend90_")
		extendPassword(pass, 90)
		sendTelegram(token, adminID,
			fmt.Sprintf("✅ Подписка `%s` продлена на 90 дней", pass),
			nil,
		)

	} else if strings.HasPrefix(data, "expiremenu_") {
		pass := strings.TrimPrefix(data, "expiremenu_")

		dbMutex.Lock()
		entry, exists := db.Passwords[pass]

		var txt string
		if exists && entry != nil {
			if entry.ExpiresAt > 0 {
				expireTime := time.Unix(entry.ExpiresAt, 0)
				remaining := int(time.Until(expireTime).Hours() / 24)
				if remaining < 0 {
					remaining = 0
				}

				txt = fmt.Sprintf(
					"📅 *Управление сроком*\n\nТекущий срок: %s\nОсталось: %d дней",
					expireTime.Format("02.01.2006"),
					remaining,
				)
			} else {
				txt = "📅 *Управление сроком*\n\nПодписка бессрочная."
			}
		} else {
			txt = "❌ Подписка не найдена."
		}
		dbMutex.Unlock()

		editTelegram(
			token,
			adminID,
			messageID,
			txt,
			map[string]interface{}{
				"inline_keyboard": [][]map[string]interface{}{
					{
						{
							"text":          "➕ Продлить",
							"callback_data": telegramSensitiveCallback("extend_" + pass),
						},
					},
					{
						{
							"text":          "✏️ Установить остаток дней",
							"callback_data": telegramSensitiveCallback("setdays_" + pass),
						},
					},
					{
						{
							"text":          "◀️ Назад",
							"callback_data": telegramSensitiveCallback("viewpass_" + pass),
						},
					},
				},
			},
		)

	} else if strings.HasPrefix(data, "extend_") {
		pass := strings.TrimPrefix(data, "extend_")

		tgState.TargetPassword = pass
		tgState.WaitingExtendDays = true

		sendTelegram(
			token,
			adminID,
			"📅 На сколько дней продлить подписку?\n\nВведите число дней:",
			nil,
		)

	} else if strings.HasPrefix(data, "setdays_") {
		pass := strings.TrimPrefix(data, "setdays_")

		tgState.TargetPassword = pass
		tgState.WaitingSetDays = true

		sendTelegram(
			token,
			adminID,
			"✏️ Введите, сколько дней должно остаться у подписки:",
			nil,
		)

	} else if strings.HasPrefix(data, "confirm_delsub_") {
		pass := strings.TrimPrefix(data, "confirm_delsub_")

		editTelegram(
			token,
			adminID,
			messageID,
			"⚠️ *Удалить подписку?*\n\nБудут удалены:\n• подписка\n• пароль\n• все устройства\n• доступ WireGuard\n\nЭто действие необратимо.",
			map[string]interface{}{
				"inline_keyboard": [][]map[string]interface{}{
					{
						{
							"text":          "🗑 Да, удалить",
							"callback_data": telegramSensitiveCallback("delsub_" + pass),
						},
					},
					{
						{
							"text":          "❌ Отмена",
							"callback_data": telegramSensitiveCallback("viewpass_" + pass),
						},
					},
				},
			},
		)

	} else if strings.HasPrefix(data, "delsub_") {
		pass := strings.TrimPrefix(data, "delsub_")

		dbMutex.Lock()
		removed := []*ClientDevice{}
		removeWrapPassword := false

		// Удаляем подписку у пользователя
		for _, user := range db.Users {
			if user.SubscriptionID == pass {
				user.SubscriptionStatus = "inactive"
				user.SubscriptionPlan = ""
				user.SubscriptionExpires = 0
				user.DeviceLimit = 0
				user.SubscriptionID = ""
				break
			}
		}

		// Удаляем пароль и все устройства
		entry, exists := db.Passwords[pass]
		if exists && entry != nil {
			removed = unbindDevices(entry, "")
			purgeRemovedDeviceStatsLocked(removed)
			delete(db.Passwords, pass)
			removeWrapPassword = true
		}

		saveDBLocked()
		dbMutex.Unlock()
		if removeWrapPassword {
			serverWrapKeys.RemovePassword(pass)
		}
		applyRemovedDeviceRuntimeState(wgDev, removed)

		showUsersList(token, adminID, messageID, "all", 0)

	} else if strings.HasPrefix(data, "delpass_") {
		pass := strings.TrimPrefix(data, "delpass_")
		dbMutex.Lock()
		removed := []*ClientDevice{}
		removeWrapPassword := false
		entry, exists := db.Passwords[pass]
		if exists && entry != nil {
			removed = unbindDevices(entry, "")
			purgeRemovedDeviceStatsLocked(removed)
		}
		delete(db.Passwords, pass)
		removeWrapPassword = true
		saveDBLocked()
		dbMutex.Unlock()
		if removeWrapPassword {
			serverWrapKeys.RemovePassword(pass)
		}
		applyRemovedDeviceRuntimeState(wgDev, removed)

		showUsersList(token, adminID, messageID, "all", 0)

	} else if strings.HasPrefix(data, "deldev_") {
		devID := strings.TrimPrefix(data, "deldev_")
		dbMutex.Lock()
		removed := []*ClientDevice{}
		dev, exists := db.Devices[devID]
		if exists {
			removed = append(removed, dev)
			delete(db.Devices, devID)
			// Очищаем привязку из пароля
			for _, entry := range db.Passwords {
				if entry != nil {
					if entry.DeviceID == devID {
						entry.DeviceID = ""
					}
					newIDs := []string{}
					for _, id := range entry.DeviceIDs {
						if id != devID {
							newIDs = append(newIDs, id)
						}
					}
					entry.DeviceIDs = newIDs
				}
			}
			purgeRemovedDeviceStatsLocked(removed)
			saveDBLocked()
		}
		dbMutex.Unlock()
		applyRemovedDeviceRuntimeState(wgDev, removed)
		sendTelegram(token, adminID, fmt.Sprintf("✅ Устройство `%s` удалено", devID), nil)

	} else if data == "backlist" {
		showUsersList(token, adminID, messageID, "all", 0)
	}
}
