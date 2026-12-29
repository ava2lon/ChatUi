package com.ava2lon.tapchat.database
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import java.util.UUID
import kotlinx.coroutines.flow.Flow

@Dao
interface UserProfileDao {
    @Query("SELECT * FROM user_profiles WHERE user_id = :id LIMIT 1")
    suspend fun getById(id: UUID): UserProfile?
    @Query("SELECT * FROM user_profiles WHERE user_id = :id LIMIT 1")
    fun observeById(id: UUID): Flow<UserProfile?>
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(profile: UserProfile)
    @Query("DELETE FROM user_profiles WHERE user_id = :id")
    suspend fun deleteById(id: UUID)
}
