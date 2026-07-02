package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.api.ExerciseResponse
import com.example.data.database.AppDatabase
import com.example.data.entity.ChatMessage
import com.example.data.entity.SavedQuestion
import com.example.data.entity.UserProfile
import com.example.data.repository.StudyRepository
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

sealed interface ExerciseUiState {
    object Idle : ExerciseUiState
    object Loading : ExerciseUiState
    data class Success(
        val exercise: ExerciseResponse,
        val selectedOptionIndex: Int? = null,
        val isAnswered: Boolean = false,
        val isCorrect: Boolean = false
    ) : ExerciseUiState
    data class Error(val message: String) : ExerciseUiState
}

class StudyViewModel(application: Application) : AndroidViewModel(application) {
    private val database = AppDatabase.getDatabase(application)
    private val repository = StudyRepository(database.studyDao())

    // --- State Observables ---
    val userProfile: StateFlow<UserProfile?> = repository.userProfile
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = null
        )

    val allSavedQuestions: StateFlow<List<SavedQuestion>> = repository.getAllSavedQuestions()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    // Current screen navigation state
    private val _currentSubject = MutableStateFlow<String?>(null)
    val currentSubject: StateFlow<String?> = _currentSubject.asStateFlow()

    // Chat History for selected subject and grade
    private val _chatHistory = MutableStateFlow<List<ChatMessage>>(emptyList())
    val chatHistory: StateFlow<List<ChatMessage>> = _chatHistory.asStateFlow()

    private val _isChatLoading = MutableStateFlow(false)
    val isChatLoading: StateFlow<Boolean> = _isChatLoading.asStateFlow()

    // Exercise UI state
    private val _exerciseUiState = MutableStateFlow<ExerciseUiState>(ExerciseUiState.Idle)
    val exerciseUiState: StateFlow<ExerciseUiState> = _exerciseUiState.asStateFlow()

    // Temporary chat job to handle state updates
    fun selectSubject(subject: String, grade: Int) {
        _currentSubject.value = subject
        viewModelScope.launch {
            repository.getChatHistory(subject, grade).collect { messages ->
                _chatHistory.value = messages
            }
        }
        // Reset exercise state for new subject
        _exerciseUiState.value = ExerciseUiState.Idle
    }

    fun deselectSubject() {
        _currentSubject.value = null
        _chatHistory.value = emptyList()
        _exerciseUiState.value = ExerciseUiState.Idle
    }

    // --- Actions ---

    fun registerUser(name: String, grade: Int) {
        viewModelScope.launch {
            repository.saveUserProfile(
                UserProfile(
                    name = name.ifBlank { "Estudante" },
                    grade = grade,
                    xp = 0,
                    level = 1,
                    streak = 1,
                    lastStudyTimestamp = System.currentTimeMillis()
                )
            )
        }
    }

    fun updateGrade(grade: Int) {
        viewModelScope.launch {
            userProfile.value?.let { profile ->
                repository.saveUserProfile(profile.copy(grade = grade))
            }
        }
    }

    fun sendChatMessage(subject: String, grade: Int, messageText: String) {
        if (messageText.isBlank()) return
        viewModelScope.launch {
            // Append message locally to keep UI super responsive
            val currentMsgList = _chatHistory.value.toMutableList()
            currentMsgList.add(ChatMessage(subject = subject, grade = grade, role = "user", messageText = messageText))
            _chatHistory.value = currentMsgList

            _isChatLoading.value = true
            val response = repository.getTutorResponse(subject, grade, messageText, _chatHistory.value.dropLast(1))
            _isChatLoading.value = false

            // Reward standard study XP for chatting!
            repository.addXp(10)
        }
    }

    fun clearChat(subject: String, grade: Int) {
        viewModelScope.launch {
            repository.clearChatHistory(subject, grade)
            _chatHistory.value = emptyList()
        }
    }

    fun generateExercise(subject: String, grade: Int, topic: String? = null) {
        viewModelScope.launch {
            _exerciseUiState.value = ExerciseUiState.Loading
            val exercise = repository.generateExercise(subject, grade, topic)
            if (exercise != null) {
                _exerciseUiState.value = ExerciseUiState.Success(exercise)
            } else {
                _exerciseUiState.value = ExerciseUiState.Error("Não foi possível gerar um exercício. Verifique se a sua chave de API do Gemini está configurada.")
            }
        }
    }

    fun submitAnswer(optionIndex: Int) {
        val currentState = _exerciseUiState.value
        if (currentState is ExerciseUiState.Success && !currentState.isAnswered) {
            val exercise = currentState.exercise
            val isCorrect = optionIndex == exercise.correctAnswerIndex
            
            _exerciseUiState.value = currentState.copy(
                selectedOptionIndex = optionIndex,
                isAnswered = true,
                isCorrect = isCorrect
            )

            viewModelScope.launch {
                // Award XP
                val earnedXp = if (isCorrect) 25 else 10
                repository.addXp(earnedXp)

                // Save question to database history
                val profile = userProfile.value
                val currentGrade = profile?.grade ?: 5
                
                repository.insertSavedQuestion(
                    SavedQuestion(
                        grade = currentGrade,
                        subject = _currentSubject.value ?: "Geral",
                        questionText = exercise.questionText,
                        optionA = exercise.optionA,
                        optionB = exercise.optionB,
                        optionC = exercise.optionC,
                        optionD = exercise.optionD,
                        correctAnswerIndex = exercise.correctAnswerIndex,
                        selectedAnswerIndex = optionIndex,
                        isCorrect = isCorrect,
                        explanation = exercise.explanation
                    )
                )
            }
        }
    }

    fun resetExercise() {
        _exerciseUiState.value = ExerciseUiState.Idle
    }
}
