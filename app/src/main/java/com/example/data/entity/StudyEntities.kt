package com.example.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "user_profile")
data class UserProfile(
    @PrimaryKey val id: Int = 1,
    val name: String,
    val grade: Int, // 1 to 9 representing 1º to 9º ano
    val xp: Int = 0,
    val level: Int = 1,
    val streak: Int = 1,
    val lastStudyTimestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "saved_questions")
data class SavedQuestion(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val grade: Int,
    val subject: String,
    val questionText: String,
    val optionA: String,
    val optionB: String,
    val optionC: String,
    val optionD: String,
    val correctAnswerIndex: Int, // 0=A, 1=B, 2=C, 3=D
    val selectedAnswerIndex: Int,
    val isCorrect: Boolean,
    val explanation: String,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "chat_messages")
data class ChatMessage(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val subject: String,
    val grade: Int,
    val role: String, // "user" or "model"
    val messageText: String,
    val timestamp: Long = System.currentTimeMillis()
)
