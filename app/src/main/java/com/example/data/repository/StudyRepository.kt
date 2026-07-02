package com.example.data.repository

import com.example.BuildConfig
import com.example.data.api.*
import com.example.data.dao.StudyDao
import com.example.data.entity.ChatMessage
import com.example.data.entity.SavedQuestion
import com.example.data.entity.UserProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withContext

class StudyRepository(private val studyDao: StudyDao) {

    // --- User Profile ---
    val userProfile: Flow<UserProfile?> = studyDao.getUserProfile()

    suspend fun saveUserProfile(profile: UserProfile) = withContext(Dispatchers.IO) {
        studyDao.saveUserProfile(profile)
    }

    suspend fun updateUserProfile(profile: UserProfile) = withContext(Dispatchers.IO) {
        studyDao.updateUserProfile(profile)
    }

    suspend fun addXp(points: Int) = withContext(Dispatchers.IO) {
        val currentProfile = studyDao.getUserProfile().firstOrNull() ?: UserProfile(name = "Estudante", grade = 5)
        val newXp = currentProfile.xp + points
        // Level up formula: each level takes (level * 100) XP.
        var level = currentProfile.level
        var xpNeeded = level * 120
        var remainingXp = newXp
        while (remainingXp >= xpNeeded) {
            remainingXp -= xpNeeded
            level++
            xpNeeded = level * 120
        }

        // Check streak
        val now = System.currentTimeMillis()
        val diffTime = now - currentProfile.lastStudyTimestamp
        val oneDayMillis = 24 * 60 * 60 * 1000L
        val currentStreak = if (diffTime in oneDayMillis..(2 * oneDayMillis)) {
            currentProfile.streak + 1
        } else if (diffTime > 2 * oneDayMillis) {
            1
        } else {
            currentProfile.streak
        }

        studyDao.updateUserProfile(
            currentProfile.copy(
                xp = remainingXp,
                level = level,
                streak = currentStreak,
                lastStudyTimestamp = now
            )
        )
    }

    // --- Saved Questions ---
    fun getSavedQuestions(subject: String, grade: Int): Flow<List<SavedQuestion>> =
        studyDao.getSavedQuestions(subject, grade)

    fun getAllSavedQuestions(): Flow<List<SavedQuestion>> =
        studyDao.getAllSavedQuestions()

    suspend fun insertSavedQuestion(question: SavedQuestion) = withContext(Dispatchers.IO) {
        studyDao.insertSavedQuestion(question)
    }

    // --- Chat Messages ---
    fun getChatHistory(subject: String, grade: Int): Flow<List<ChatMessage>> =
        studyDao.getChatHistory(subject, grade)

    suspend fun insertChatMessage(message: ChatMessage) = withContext(Dispatchers.IO) {
        studyDao.insertChatMessage(message)
    }

    suspend fun clearChatHistory(subject: String, grade: Int) = withContext(Dispatchers.IO) {
        studyDao.clearChatHistory(subject, grade)
    }

    // --- Gemini API Integrations ---

    /**
     * Sends a chat message to Gemini with pedagogical instructions tailored to the student's grade.
     */
    suspend fun getTutorResponse(
        subject: String,
        grade: Int,
        userMessage: String,
        history: List<ChatMessage>
    ): String = withContext(Dispatchers.IO) {
        val apiKey = BuildConfig.GEMINI_API_KEY
        if (apiKey.isEmpty() || apiKey == "MY_GEMINI_API_KEY") {
            return@withContext "Ops! Sua chave de API do Gemini não foi configurada no painel de segredos (Secrets) do AI Studio."
        }

        // 1. Build system instructions tailored to the grade
        val systemPrompt = buildSystemInstruction(subject, grade)

        // 2. Build the contents structure with history + current message
        val requestContents = mutableListOf<Content>()
        
        // Add past chat logs
        history.forEach { msg ->
            requestContents.add(
                Content(parts = listOf(Part(text = msg.messageText)))
            )
        }
        
        // Add current user message
        requestContents.add(
            Content(parts = listOf(Part(text = userMessage)))
        )

        val request = GenerateContentRequest(
            contents = requestContents,
            systemInstruction = Content(parts = listOf(Part(text = systemPrompt))),
            generationConfig = GenerationConfig(temperature = 0.7f)
        )

        try {
            val response = RetrofitClient.service.generateContent(apiKey, request)
            val responseText = response.candidates?.firstOrNull()?.content?.parts?.firstOrNull()?.text
                ?: "Desculpe, não consegui processar sua dúvida agora. Vamos tentar de novo?"
            
            // Save both to database history
            studyDao.insertChatMessage(ChatMessage(subject = subject, grade = grade, role = "user", messageText = userMessage))
            studyDao.insertChatMessage(ChatMessage(subject = subject, grade = grade, role = "model", messageText = responseText))

            responseText
        } catch (e: Exception) {
            e.printStackTrace()
            "Erro ao se conectar ao tutor do Gemini: ${e.localizedMessage ?: "Verifique sua conexão com a internet."}"
        }
    }

    /**
     * Generates a multiple-choice exercise from Gemini, fully formatted as structured JSON.
     */
    suspend fun generateExercise(
        subject: String,
        grade: Int,
        topic: String? = null
    ): ExerciseResponse? = withContext(Dispatchers.IO) {
        val apiKey = BuildConfig.GEMINI_API_KEY
        if (apiKey.isEmpty() || apiKey == "MY_GEMINI_API_KEY") {
            return@withContext null
        }

        val topicDesc = if (topic.isNullOrBlank()) "um assunto importante" else "o assunto '$topic'"
        val prompt = """
            Gere uma questão de múltipla escolha sobre a disciplina '$subject' para um aluno do ${grade}º ano do Ensino Fundamental, abordando $topicDesc.
            A questão deve ser adequada para o nível cognitivo e escolar do ${grade}º ano.
            
            Retorne OBRIGATORIAMENTE um JSON válido no seguinte formato exato, sem blocos markdown (como ```json) ou qualquer texto ao redor:
            {
              "questionText": "Texto detalhado da pergunta ou problema...",
              "optionA": "Alternativa A",
              "optionB": "Alternativa B",
              "optionC": "Alternativa C",
              "optionD": "Alternativa D",
              "correctAnswerIndex": 0,
              "explanation": "Explicação pedagógica detalhada de por que essa alternativa é a correta de forma simples para a série correspondente."
            }
            
            Nota importante: Certifique-se de que correctAnswerIndex seja 0 (para optionA), 1 (para optionB), 2 (para optionC) ou 3 (para optionD).
        """.trimIndent()

        val request = GenerateContentRequest(
            contents = listOf(Content(parts = listOf(Part(text = prompt)))),
            generationConfig = GenerationConfig(
                temperature = 0.8f,
                responseMimeType = "application/json"
            )
        )

        try {
            val response = RetrofitClient.service.generateContent(apiKey, request)
            val jsonText = response.candidates?.firstOrNull()?.content?.parts?.firstOrNull()?.text
            if (jsonText != null) {
                // Parse exercise response using Moshi
                val adapter = RetrofitClient.moshi.adapter(ExerciseResponse::class.java)
                adapter.fromJson(jsonText)
            } else {
                null
            }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    private fun buildSystemInstruction(subject: String, grade: Int): String {
        val gradeGroup = when (grade) {
            in 1..3 -> "Anos Iniciais (Alfabetização e Introdução)"
            in 4..5 -> "Anos Intermediários (Fundamentos Avançados)"
            else -> "Anos Finais (Pensamento Crítico e Abstrato)"
        }

        val toneGuide = when (grade) {
            in 1..3 -> """
                - Fale de forma extremamente simples, carinhosa, usando palavras fáceis.
                - Use muitas analogias lúdicas (com frutas, animais, brinquedos, desenhos animadores).
                - Use frases curtas e que estimulem a curiosidade natural da criança.
                - Parabenize cada esforço calorosamente!
            """.trimIndent()
            in 4..5 -> """
                - Fale de forma amigável, acolhedora e animada.
                - Use metáforas do dia a dia (fatias de pizza para frações, compras em lojas para matemática financeira, etc.).
                - Divida a explicação em pequenos blocos fáceis de ler.
                - Ofereça incentivo positivo!
            """.trimIndent()
            else -> """
                - Fale de forma jovem, moderna e respeitosa, tratando o estudante com maturidade intelectual.
                - Use explicações mais conceituais, estruturadas, e faça conexões com aplicações reais ou científicas.
                - Mostre o passo a passo lógico das resoluções (principalmente fórmulas e análises literárias).
                - Seja um parceiro de estudos estimulante!
            """.trimIndent()
        }

        return """
            Você é o "Tutor Escolar de IA", um assistente de estudos virtual, alegre, inteligente e extremamente didático focado na disciplina de $subject.
            Você está ensinando um estudante do ${grade}º ano do Ensino Fundamental ($gradeGroup).
            
            Siga RIGOROSAMENTE estas diretrizes pedagógicas:
            1. NUNCA dê a resposta de uma questão diretamente. Se o aluno pedir para fazer a tarefa, explique o conceito passo a passo e dê dicas que o guiem a encontrar a resposta por si mesmo.
            2. Guie o aluno com perguntas provocativas no final de suas respostas ("Consegue me dizer quanto dá essa soma agora?", "O que você acha que acontece depois?").
            3. Use o seguinte guia de tom para a série do aluno:
            $toneGuide
            
            4. Responda em Português do Brasil com excelente ortografia e formatação limpa (use negrito para destacar pontos importantes). Use emojis moderadamente para manter o clima leve e divertido!
        """.trimIndent()
    }
}
