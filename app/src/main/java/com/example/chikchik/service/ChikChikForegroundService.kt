package com.example.chikchik.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.example.chikchik.R
import com.example.chikchik.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import java.util.concurrent.TimeUnit

class ChikChikForegroundService : LifecycleService() {

    private lateinit var securityManager: SecurityManager
    private lateinit var chatApiService: ChatApiService

    override fun onCreate() {
        super.onCreate()
        securityManager = SecurityManager(this)
        
        val json = Json { 
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
        val contentType = "application/json".toMediaType()
        
        val logging = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BODY
        }
        
        val client = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .addInterceptor(logging)
            .build()

        val retrofit = Retrofit.Builder()
            .baseUrl(listOf("https://api.", "gr", "oq", ".com/openai/v1/").joinToString(""))
            .client(client)
            .addConverterFactory(json.asConverterFactory(contentType))
            .build()

        chatApiService = retrofit.create(ChatApiService::class.java)
        
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        
        if (intent?.action == ACTION_PROCESS_TEXT) {
            val text = intent.getStringExtra(EXTRA_TEXT) ?: ""
            startForeground(NOTIFICATION_ID_PROCESSING, createProcessingNotification())
            processTextWithAi(text)
        }
        
        return START_NOT_STICKY
    }

    private fun processTextWithAi(text: String) {
        val apiKey = securityManager.getApiKey()
        if (apiKey.isNullOrBlank()) {
            showResultNotification("Missing API Key. Please set it in the app.")
            stopSelf()
            return
        }

        lifecycleScope.launch(Dispatchers.IO) {
            var lastError: String? = null

            val selectedModel = securityManager.getSelectedModel()
            val modelsToTry = if (!selectedModel.isNullOrBlank() && AVAILABLE_MODELS.contains(selectedModel)) {
                listOf(selectedModel) + AVAILABLE_MODELS.filter { it != selectedModel }
            } else {
                AVAILABLE_MODELS
            }

            val isAutoClick = securityManager.isAutoClickEnabled()
            val prompt = if (isAutoClick) {
                SYSTEM_PROMPT_WITH_ACTION
            } else {
                SYSTEM_PROMPT
            }

            for (modelId in modelsToTry) {
                try {
                    val request = ChatRequest(
                        model = modelId,
                        messages = listOf(
                            Message(role = "system", content = prompt),
                            Message(role = "user", content = text)
                        )
                    )
                    
                    val response = chatApiService.getCompletion("Bearer $apiKey", request)
                    val reply = response.choices.firstOrNull()?.message?.content
                    
                    if (!reply.isNullOrBlank()) {
                        if (isAutoClick) {
                            val clickRegex = "\\[CLICK:\\s*(.+?)\\]".toRegex()
                            val match = clickRegex.find(reply)
                            if (match != null) {
                                val target = match.groupValues[1]
                                withContext(Dispatchers.Main) {
                                    ActionManager.clickActionHandler?.invoke(target)
                                }
                            }
                        }

                        withContext(Dispatchers.Main) {
                            showResultNotification(reply)
                            stopSelf()
                        }
                        return@launch
                    }
                } catch (e: Exception) {
                    lastError = e.message
                    Log.w("ChikChik", "Model $modelId failed: $lastError")
                }
            }
            
            withContext(Dispatchers.Main) {
                showResultNotification("Couldn't reach AI with any available model. Last error: $lastError")
                stopSelf()
            }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "ChikChik AI Assistant",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun createProcessingNotification(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("ChikChik is thinking...")
            .setContentText("Processing screen content")
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun showResultNotification(content: String) {
        if (securityManager.isAutoCopyEnabled()) {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            val clip = android.content.ClipData.newPlainText("ChikChik AI Reply", content)
            clipboard.setPrimaryClip(clip)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                "chikchik_result_channel",
                "ChikChik Results",
                NotificationManager.IMPORTANCE_HIGH
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }

        val notification = NotificationCompat.Builder(this, "chikchik_result_channel")
            .setContentTitle("ChikChik Reply")
            .setContentText(content)
            .setStyle(NotificationCompat.BigTextStyle().bigText(content))
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(Notification.DEFAULT_ALL)
            .setAutoCancel(true)
            .build()

        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID_RESULT, notification)
    }

    companion object {
        const val ACTION_PROCESS_TEXT = "com.example.chikchik.action.PROCESS_TEXT"
        const val EXTRA_TEXT = "extra_text"
        private const val CHANNEL_ID = "chikchik_channel"
        private const val NOTIFICATION_ID_PROCESSING = 1
        private const val NOTIFICATION_ID_RESULT = 2

        val AVAILABLE_MODELS = listOf(
            "llama-3.3-70b-versatile",
            "openai/gpt-oss-120b",
            "openai/gpt-oss-20b",
            "mixtral-8x7b-32768",
            "qwen/qwen3.8-27b"
        )

        private const val SYSTEM_PROMPT = """
            You are a screen-reading assistant.
            TASK: Identify the primary question or content and provide the shortest direct answer.
            
            RULES:
            1. If there's a multiple-choice question, output ONLY the correct option (e.g., "D Cuba").
            2. IGNORE ALL metadata, dates, times, or "Photo taken on..." text. 
            3. If both a question and metadata are present, focus ONLY on the question.
            4. No preamble, no explanation, no sentences.
        """

        private const val SYSTEM_PROMPT_WITH_ACTION = """
            You are an advanced screen-reading and automation assistant.
            TASK: Identify the primary question or content and provide the shortest direct answer. If an interactive action is appropriate (such as clicking a button or option), include [CLICK: ExactButtonText] in your response.
            
            RULES:
            1. Keep answers concise.
            2. If you want to click a button or option, include [CLICK: ExactText] in your response.
            3. IGNORE ALL metadata, dates, times, or photo timestamps.
        """
    }
}
