package com.example.data.dao

import androidx.room.*
import com.example.data.entity.ChatMessage
import com.example.data.entity.SavedQuestion
import com.example.data.entity.UserProfile
import kotlinx.coroutines.flow.Flow

@Dao
interface StudyDao {
    @Query("SELECT * FROM user_profile WHERE id = 1 LIMIT 1")
    fun getUserProfile(): Flow<UserProfile?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveUserProfile(profile: UserProfile)

    @Update
    suspend fun updateUserProfile(profile: UserProfile)

    @Query("SELECT * FROM saved_questions WHERE subject = :subject AND grade = :grade ORDER BY timestamp DESC")
    fun getSavedQuestions(subject: String, grade: Int): Flow<List<SavedQuestion>>

    @Query("SELECT * FROM saved_questions ORDER BY timestamp DESC")
    fun getAllSavedQuestions(): Flow<List<SavedQuestion>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSavedQuestion(question: SavedQuestion)

    @Query("SELECT * FROM chat_messages WHERE subject = :subject AND grade = :grade ORDER BY timestamp ASC")
    fun getChatHistory(subject: String, grade: Int): Flow<List<ChatMessage>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChatMessage(message: ChatMessage)

    @Query("DELETE FROM chat_messages WHERE subject = :subject AND grade = :grade")
    suspend fun clearChatHistory(subject: String, grade: Int)
}
