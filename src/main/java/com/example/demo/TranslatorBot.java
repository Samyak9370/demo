package com.example.demo;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.json.JSONArray;
import org.telegram.telegrambots.bots.TelegramLongPollingBot;
import org.telegram.telegrambots.meta.TelegramBotsApi;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.ReplyKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.KeyboardButton;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.KeyboardRow;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
import org.telegram.telegrambots.updatesreceivers.DefaultBotSession;

public class TranslatorBot extends TelegramLongPollingBot {

    // --- Configuration ---
    private static final String BOT_TOKEN = "8085287458:AAHnAj-MqPh45WWL8zmR1XNRTyuQgTHf0i4";
    private static final String BOT_USERNAME = "WortPilotBot";

    // Maps to store the state and original text for each user's conversation
    private final Map<Long, String> userState = new HashMap<>();
    private final Map<Long, String> userOriginalText = new HashMap<>();

    @Override
    public String getBotUsername() {
        return BOT_USERNAME;
    }

    @Override
    public String getBotToken() {
        return BOT_TOKEN;
    }

    /**
     * This method is the main entry point for all messages.
     * It manages the conversation state for each user.
     */
    @Override
    public void onUpdateReceived(Update update) {
        if (update.hasMessage() && update.getMessage().hasText()) {
            String messageText = update.getMessage().getText();
            long chatId = update.getMessage().getChatId();
            String currentState = userState.get(chatId);

            if (messageText.equals("/start")) {
                sendMessage(chatId, "Hello! Please send me any text in English, German, or Arabic to get started.");
                userState.remove(chatId); // Reset state
                return;
            }

            if (currentState != null && currentState.equals("AWAITING_DIRECTION_CHOICE")) {
                handleDirectionSelection(chatId, messageText);
            } else {
                // This is a new message, so detect language and offer options
                handleInitialText(chatId, messageText);
            }
        }
    }

    /**
     * Handles the initial text from the user, detects the language,
     * and sends the appropriate translation options.
     */
    private void handleInitialText(long chatId, String text) {
        String detectedLang = detectLanguage(text);

        if (detectedLang.equals("unknown")) {
            sendMessage(chatId, "Sorry, I could not detect the language. Please try sending text in English, German, or Arabic.");
            return;
        }

        // Store the user's text and set their state
        userOriginalText.put(chatId, text);
        userState.put(chatId, "AWAITING_DIRECTION_CHOICE");

        // Send the keyboard with relevant options
        sendTranslationOptionsKeyboard(chatId, detectedLang);
    }

    /**
     * Handles the user's choice of translation direction from the keyboard.
     */
    private void handleDirectionSelection(long chatId, String choice) {
        String originalText = userOriginalText.get(chatId);
        if (originalText == null) {
            sendMessage(chatId, "Something went wrong. Please send the text you want to translate again.");
            userState.remove(chatId);
            return;
        }

        String sourceLang = "";
        String targetLang = "";

        switch (choice) {
            case "English → German":
                sourceLang = "en";
                targetLang = "de";
                break;
            case "English → Arabic":
                sourceLang = "en";
                targetLang = "ar";
                break;
            case "German → English":
                sourceLang = "de";
                targetLang = "en";
                break;
            case "Arabic → English":
                sourceLang = "ar";
                targetLang = "en";
                break;
            default:
                sendMessage(chatId, "That's not a valid option. Please send new text to start over.");
                userState.remove(chatId);
                return;
        }

        try {
            String translatedText = translate(sourceLang, targetLang, originalText);
            sendMessage(chatId, translatedText);
        } catch (IOException | InterruptedException e) {
            e.printStackTrace();
            sendMessage(chatId, "Sorry, an error occurred during translation.");
        } finally {
            // Reset state for the next translation
            userState.remove(chatId);
            userOriginalText.remove(chatId);
        }
    }

    /**
     * Sends a keyboard with translation options based on the detected language.
     */
    private void sendTranslationOptionsKeyboard(long chatId, String detectedLanguage) {
        SendMessage message = new SendMessage();
        message.setChatId(chatId);
        message.setText("Language detected: " + detectedLanguage.toUpperCase() + ". Please choose a translation direction:");

        ReplyKeyboardMarkup keyboardMarkup = new ReplyKeyboardMarkup();
        List<KeyboardRow> keyboard = new ArrayList<>();
        KeyboardRow row = new KeyboardRow();

        switch (detectedLanguage) {
            case "en":
                row.add(new KeyboardButton("English → German"));
                row.add(new KeyboardButton("English → Arabic"));
                break;
            case "de":
                row.add(new KeyboardButton("German → English"));
                break;
            case "ar":
                row.add(new KeyboardButton("Arabic → English"));
                break;
        }

        keyboard.add(row);
        keyboardMarkup.setKeyboard(keyboard);
        keyboardMarkup.setResizeKeyboard(true);
        keyboardMarkup.setOneTimeKeyboard(true);
        message.setReplyMarkup(keyboardMarkup);

        try {
            execute(message);
        } catch (TelegramApiException e) {
            e.printStackTrace();
        }
    }

    /**
     * A simple helper method to send a plain text message.
     */
    private void sendMessage(long chatId, String text) {
        SendMessage message = new SendMessage();
        message.setChatId(chatId);
        message.setText(text);
        try {
            execute(message);
        } catch (TelegramApiException e) {
            e.printStackTrace();
        }
    }

    /**
     * A simple language detection method based on character sets.
     */
    private String detectLanguage(String text) {
        // Check for Arabic characters
        for (char c : text.toCharArray()) {
            if (Character.UnicodeBlock.of(c) == Character.UnicodeBlock.ARABIC) {
                return "ar";
            }
        }
        // Check for German-specific characters
        if (text.matches(".*[äöüÄÖÜß].*")) {
            return "de";
        }
        // Assume English otherwise (this is a simplification)
        return "en";
    }


    /**
     * A helper method to call the Google Translate endpoint.
     */
    private String translate(String sourceLang, String targetLang, String text) throws IOException, InterruptedException {
        String encodedText = URLEncoder.encode(text, StandardCharsets.UTF_8);
        String urlStr = "https://translate.googleapis.com/translate_a/single?client=gtx&sl="
                + sourceLang + "&tl=" + targetLang + "&dt=t&q=" + encodedText;

        HttpClient client = HttpClient.newHttpClient();
        HttpRequest request = HttpRequest.newBuilder().uri(URI.create(urlStr)).build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

        JSONArray jsonResponse = new JSONArray(response.body());
        JSONArray translations = jsonResponse.getJSONArray(0);
        StringBuilder translatedText = new StringBuilder();
        for (int i = 0; i < translations.length(); i++) {
            JSONArray translationArray = translations.getJSONArray(i);
            translatedText.append(translationArray.getString(0));
        }
        return translatedText.toString();
    }

    /**
     * Main method to start the bot.
     */
    public static void main(String[] args) {
        try {
            TelegramBotsApi botsApi = new TelegramBotsApi(DefaultBotSession.class);
            botsApi.registerBot(new TranslatorBot());
            System.out.println("Bot started and is polling for messages...");
        } catch (TelegramApiException e) {
            e.printStackTrace();
        }
    }
}
