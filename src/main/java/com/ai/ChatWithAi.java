package com.ai;

import java.awt.BorderLayout;
import java.awt.event.ActionEvent;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.TimeUnit;

import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;

import org.json.JSONArray;
import org.json.JSONObject;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

public class ChatWithAi {

    static volatile Process ttsProcess;
    static final Path CHAT_FILE = Paths.get("chat_history.txt");

    private static final String API_KEY = "AIzaSyD9jGubVNOyGaYP5NSz0wx6den2rVFyDNw";
    private static final String API_URL =
            "https://generativelanguage.googleapis.com/v1/models/gemini-2.5-flash:generateContent?key=" + API_KEY;

    private static final MediaType JSON = MediaType.parse("application/json");

    private static final OkHttpClient client = new OkHttpClient.Builder()
            .connectTimeout(60, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .protocols(List.of(Protocol.HTTP_1_1))
            .retryOnConnectionFailure(true)
            .build();

    // ================= GUI COMPONENTS =================
    private static JTextArea chatArea;
    private static JTextField inputField;

    public static void main(String[] args) {
        SwingUtilities.invokeLater(ChatWithAi::createGUI);
    }

    static void createGUI() {
        JFrame frame = new JFrame("🤖 AI Chat Assistant");
        frame.setSize(600, 500);
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

        chatArea = new JTextArea();
        chatArea.setEditable(false);
        chatArea.setLineWrap(true);
        chatArea.setWrapStyleWord(true);

        JScrollPane scrollPane = new JScrollPane(chatArea);

        inputField = new JTextField();

        JButton sendButton = new JButton("Send");
        JButton exitButton = new JButton("Exit");

        sendButton.addActionListener(ChatWithAi::handleSend);
        inputField.addActionListener(ChatWithAi::handleSend);

        exitButton.addActionListener(e -> {
            stopSpeaking();
            frame.dispose();
            System.exit(0);
        });

        JPanel bottomPanel = new JPanel(new BorderLayout());
        bottomPanel.add(inputField, BorderLayout.CENTER);

        JPanel buttonPanel = new JPanel();
        buttonPanel.add(sendButton);
        buttonPanel.add(exitButton);

        bottomPanel.add(buttonPanel, BorderLayout.EAST);

        frame.add(scrollPane, BorderLayout.CENTER);
        frame.add(bottomPanel, BorderLayout.SOUTH);

        frame.setVisible(true);
    }

    static void handleSend(ActionEvent e) {
        String userText = inputField.getText().trim();
        if (userText.isEmpty()) return;

        chatArea.append("You: " + userText + "\n");
        saveChatToFile("You", userText);
        inputField.setText("");

        // Run API call in background (important!)
        new Thread(() -> sendMessageToAI(userText)).start();
    }

    static void sendMessageToAI(String prompt) {
        JSONObject text = new JSONObject();
        text.put("text", prompt);

        JSONArray parts = new JSONArray();
        parts.put(text);

        JSONObject content = new JSONObject();
        content.put("parts", parts);

        JSONArray contents = new JSONArray();
        contents.put(content);

        JSONObject body = new JSONObject();
        body.put("contents", contents);

        Request request = new Request.Builder()
                .url(API_URL)
                .post(RequestBody.create(body.toString(), JSON))
                .build();

        try (Response response = client.newCall(request).execute()) {

            if (!response.isSuccessful()) {
                appendChat("AI: Error " + response.code());
                return;
            }

            JSONObject json = new JSONObject(response.body().string());
            String reply = json
                    .getJSONArray("candidates")
                    .getJSONObject(0)
                    .getJSONObject("content")
                    .getJSONArray("parts")
                    .getJSONObject(0)
                    .getString("text");

            appendChat("AI: " + reply);
            speak(reply);
            saveChatToFile("AI", reply);

        } catch (Exception ex) {
            appendChat("AI: ❌ " + ex.getMessage());
        }
    }

    static void appendChat(String text) {
        SwingUtilities.invokeLater(() -> chatArea.append(text + "\n"));
    }

    static void speak(String text) {
        try {
            text = text.replace("\"", "").replace("'", "");

            String command =
                    "Add-Type -AssemblyName System.Speech; " +
                    "$s = New-Object System.Speech.Synthesis.SpeechSynthesizer; " +
                    "$s.Speak('" + text + "');";

            ttsProcess = new ProcessBuilder(
                    "powershell.exe",
                    "-NoProfile",
                    "-ExecutionPolicy", "Bypass",
                    "-Command",
                    command
            ).start();

        } catch (IOException e) {
            appendChat("🔇 TTS failed");
        }
    }

    static void stopSpeaking() {
        if (ttsProcess != null && ttsProcess.isAlive()) {
            ttsProcess.destroy();
        }
    }

    static void saveChatToFile(String speaker, String message) {
        try {
            if (Files.notExists(CHAT_FILE)) {
                Files.createFile(CHAT_FILE);
            }

            String time = LocalDateTime.now()
                    .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));

            String line = "[" + time + "] " + speaker + ": " + message + System.lineSeparator();

            Files.write(CHAT_FILE, line.getBytes(), StandardOpenOption.APPEND);

        } catch (IOException e) {
            appendChat("📄 File write error");
        }
    }
}
