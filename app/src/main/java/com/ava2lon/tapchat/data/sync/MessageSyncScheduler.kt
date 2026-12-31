package com.ava2lon.tapchat.data.sync
import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import com.ava2lon.tapchat.domain.repository.MessageRepository
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit
import java.util.UUID
import kotlin.random.Random
import javax.inject.Inject
import javax.inject.Singleton
import dagger.hilt.android.qualifiers.ApplicationContext
@Singleton
class MessageSyncScheduler @Inject constructor(@ApplicationContext context:Context){
 private val workManager=WorkManager.getInstance(context)
 fun enqueue(accountId: UUID, generation: Long){
  val constraints=Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
  val request=OneTimeWorkRequestBuilder<MessageSyncWorker>()
   .setInputData(androidx.work.workDataOf("account_id" to accountId.toString(), "session_generation" to generation))
   .addTag("tapchat-message-sync-account-" + accountId)
   .setConstraints(constraints)
   .setInitialDelay(Random.nextLong(0,8_000),TimeUnit.MILLISECONDS)
   .setBackoffCriteria(BackoffPolicy.EXPONENTIAL,30,TimeUnit.SECONDS)
   .build()
  workManager.enqueueUniqueWork(UNIQUE_WORK_NAME + "-" + accountId + "-" + generation,ExistingWorkPolicy.KEEP,request)
 }
 companion object{const val UNIQUE_WORK_NAME="tapchat-message-sync"}
}
@EntryPoint
@InstallIn(SingletonComponent::class)
interface MessageSyncWorkerEntryPoint{fun messageRepository():MessageRepository; fun sessionSecurityCoordinator(): com.ava2lon.tapchat.security.session.SessionSecurityCoordinator}
class MessageSyncWorker(context:Context,parameters:WorkerParameters):CoroutineWorker(context,parameters){
 override suspend fun doWork():Result{
  val entryPoint=EntryPointAccessors.fromApplication(applicationContext,MessageSyncWorkerEntryPoint::class.java)
  val repository=entryPoint.messageRepository()
  val accountId=runCatching { UUID.fromString(inputData.getString("account_id")) }.getOrNull() ?: return Result.failure()
  val generation=inputData.getLong("session_generation",-1L)
  if(generation<0L || !entryPoint.sessionSecurityCoordinator().isAuthenticatedSessionCurrent(accountId,generation)) return Result.success()
  return try{if(repository.retryPendingMessages(accountId,generation,runAttemptCount))Result.retry() else Result.success()}
  catch(cancelled:CancellationException){throw cancelled}
  catch(_:Exception){Result.retry()}
 }
}
