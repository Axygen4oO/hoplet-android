package server

func telegramButton(text, data string) map[string]interface{} {
	return map[string]interface{}{
		"text":          text,
		"callback_data": data,
	}
}

func telegramKeyboard(rows ...[]map[string]interface{}) map[string]interface{} {
	return map[string]interface{}{
		"inline_keyboard": rows,
	}
}
