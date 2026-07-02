package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.OnboardingScreen
import com.example.ui.screens.SubjectDetailScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.StudyViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                val viewModel: StudyViewModel = viewModel()
                val profile by viewModel.userProfile.collectAsStateWithLifecycle()
                val savedQuestions by viewModel.allSavedQuestions.collectAsStateWithLifecycle()
                val currentSubject by viewModel.currentSubject.collectAsStateWithLifecycle()
                val chatHistory by viewModel.chatHistory.collectAsStateWithLifecycle()
                val isChatLoading by viewModel.isChatLoading.collectAsStateWithLifecycle()
                val exerciseState by viewModel.exerciseUiState.collectAsStateWithLifecycle()

                Surface(modifier = Modifier.fillMaxSize()) {
                    AnimatedContent(
                        targetState = Triple(profile, currentSubject, currentSubject != null),
                        transitionSpec = {
                            if (targetState.third && !initialState.third) {
                                // Sliding forward when opening a subject
                                slideInHorizontally { width -> width } + fadeIn() togetherWith
                                        slideOutHorizontally { width -> -width } + fadeOut()
                            } else {
                                // Sliding backward when returning
                                slideInHorizontally { width -> -width } + fadeIn() togetherWith
                                        slideOutHorizontally { width -> width } + fadeOut()
                            }.using(
                                SizeTransform(clip = false)
                            )
                        },
                        label = "screen_transition"
                    ) { (userProfileState, subjectState, _) ->
                        when {
                            userProfileState == null -> {
                                OnboardingScreen(
                                    onRegisterComplete = { name, grade ->
                                        viewModel.registerUser(name, grade)
                                    }
                                )
                            }
                            subjectState == null -> {
                                HomeScreen(
                                    profile = userProfileState,
                                    savedQuestions = savedQuestions,
                                    onSubjectSelected = { subject ->
                                        viewModel.selectSubject(subject, userProfileState.grade)
                                    },
                                    onChangeGrade = { newGrade ->
                                        viewModel.updateGrade(newGrade)
                                    }
                                )
                            }
                            else -> {
                                SubjectDetailScreen(
                                    subject = subjectState,
                                    grade = userProfileState.grade,
                                    chatHistory = chatHistory,
                                    isChatLoading = isChatLoading,
                                    exerciseState = exerciseState,
                                    onBack = {
                                        viewModel.deselectSubject()
                                    },
                                    onSendMessage = { msg ->
                                        viewModel.sendChatMessage(subjectState, userProfileState.grade, msg)
                                    },
                                    onClearChat = {
                                        viewModel.clearChat(subjectState, userProfileState.grade)
                                    },
                                    onGenerateExercise = { topic ->
                                        viewModel.generateExercise(subjectState, userProfileState.grade, topic)
                                    },
                                    onSubmitAnswer = { index ->
                                        viewModel.submitAnswer(index)
                                    },
                                    onResetExercise = {
                                        viewModel.resetExercise()
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
