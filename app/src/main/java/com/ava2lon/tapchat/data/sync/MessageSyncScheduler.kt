package com.ava2lon.tapchat.data.sync
import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import androidx.hilt.work.HiltWorkerFactory
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import com.ava2lon.tapchat.domain.repository.MessageRepository
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit
import kotlin.random.Random
import javax.inject.Inject
import javax.inject.Singleton
import dagger.hilt.android.qualifiers.ApplicationContext
@Singleton
class MessageSyncScheduler @Inject constructor(@ApplicationContext context:Context){
 private val workManager=WorkManager.getInstance(context)
 fun enqueue(){
  val constraints=Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
  val request=OneTimeWorkRequestBuilder<MessageSyncWorker>()
   .setConstraints(constraints)
   .setInitialDelay(Random.nextLong(0,8_000),TimeUnit.MILLISECONDS)
   .setBackoffCriteria(BackoffPolicy.EXPONENTIAL,30,TimeUnit.SECONDS)
   .build()
  workManager.enqueueUniqueWork(UNIQUE_WORK_NAME,ExistingWorkPolicy.KEEP,request)
 }
 companion object{const val UNIQUE_WORK_NAME="tapchat-message-sync"}
}
@EntryPoint
@InstallIn(SingletonComponent::class)
interface MessageSyncWorkerEntryPoint{fun messageRepository():MessageRepository}
class MessageSyncWorker(context:Context,parameters:WorkerParameters):CoroutineWorker(context,parameters){
 override suspend fun doWork():Result{
  val repository=EntryPointAccessors.fromApplication(applicationContext,MessageSyncWorkerEntryPoint::class.java).messageRepository()
  return try{if(repository.retryPendingMessages())Result.retry() else Result.success()}
  catch(cancelled:CancellationException){throw cancelled}
  catch(_:Exception){Result.retry()}
 }
}
