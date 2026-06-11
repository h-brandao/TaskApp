package com.example.taskapp

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
// Substitua os imports antigos por estes:
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query // <- Aqui garantimos que o Query é exclusivo do Room
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update

import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path

// 1. Modelo de Dados
@Entity(tableName = "tasks")
data class Task(
    @PrimaryKey val id: String,
    val title: String,
    val description: String,
    val isCompleted: Boolean = false
)

// 2. Interfaces Base
interface TaskRepository {
    suspend fun addTask(task: Task)
    suspend fun getTasks(): List<Task>
    suspend fun updateTask(task: Task)
    suspend fun deleteTask(taskId: String)
}

interface NetworkHelper {
    fun isNetworkAvailable(): Boolean
}

class NetworkHelperImpl(private val context: Context) : NetworkHelper {
    override fun isNetworkAvailable(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork ?: return false
        val capabilities = cm.getNetworkCapabilities(network) ?: return false
        return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
    }
}

// 3. Room (Banco Local)
// 1. Atualize a interface TaskDao para incluir o Delete e Update do Room
@Dao
interface TaskDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTask(task: Task)

    @Query("SELECT * FROM tasks")
    suspend fun getAllTasks(): List<Task>

    @Update
    suspend fun updateTask(task: Task)

    @Query("DELETE FROM tasks WHERE id = :taskId")
    suspend fun deleteTaskById(taskId: String)
}

@Database(entities = [Task::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun taskDao(): TaskDao
    companion object {
        @Volatile private var INSTANCE: AppDatabase? = null
        fun getDatabase(context: Context): AppDatabase =
            INSTANCE ?: synchronized(this) {
                Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "task_db")
                    .build().also { INSTANCE = it }
            }
    }
}

// 2. Atualize o LocalTaskRepository para chamar as novas funções do DAO
class LocalTaskRepository(private val taskDao: TaskDao) : TaskRepository {
    override suspend fun addTask(task: Task) = taskDao.insertTask(task)
    override suspend fun getTasks(): List<Task> = taskDao.getAllTasks()
    override suspend fun updateTask(task: Task) = taskDao.updateTask(task)
    override suspend fun deleteTask(taskId: String) = taskDao.deleteTaskById(taskId)
}

// 4. Retrofit (API Remota)
// 3. Atualize a interface TaskApiService para suportar as rotas HTTP de alteração/deleção
interface TaskApiService {
    @POST("tasks") suspend fun createTask(@Body task: Task)
    @GET("tasks") suspend fun fetchTasks(): List<Task>
    @PUT("tasks/{id}") suspend fun updateTask(@Path("id") id: String, @Body task: Task)
    @DELETE("tasks/{id}") suspend fun deleteTask(@Path("id") id: String)
}

// 4. Atualize o RemoteTaskRepository
class RemoteTaskRepository(private val apiService: TaskApiService) : TaskRepository {
    override suspend fun addTask(task: Task) = apiService.createTask(task)
    override suspend fun getTasks(): List<Task> = apiService.fetchTasks()
    override suspend fun updateTask(task: Task) = apiService.updateTask(task.id, task)
    override suspend fun deleteTask(taskId: String) = apiService.deleteTask(taskId)
}

// 5. Repositório em Cache
class CacheTaskRepository : TaskRepository {
    private val cache = mutableMapOf<String, Task>()
    override suspend fun addTask(task: Task) { cache[task.id] = task }
    override suspend fun getTasks(): List<Task> = cache.values.toList()
    override suspend fun updateTask(task: Task) { cache[task.id] = task }
    override suspend fun deleteTask(taskId: String) { cache.remove(taskId) }
}

// 6. Gerenciador (Manager exigido no roteiro)
class TaskRepositoryManager(
    private val localRepo: LocalTaskRepository,
    private val remoteRepo: RemoteTaskRepository,
    private val cacheRepo: CacheTaskRepository,
    private val networkHelper: NetworkHelper
) : TaskRepository {


    override suspend fun addTask(task: Task) {
        cacheRepo.addTask(task)
        localRepo.addTask(task)
        if (networkHelper.isNetworkAvailable()) {
            try { remoteRepo.addTask(task) } catch (e: Exception) { /* Lidar com erro */ }
        }
    }

    override suspend fun getTasks(): List<Task> {
        val cached = cacheRepo.getTasks()
        if (cached.isNotEmpty()) return cached

        return if (networkHelper.isNetworkAvailable()) {
            try {
                val remote = remoteRepo.getTasks()
                remote.forEach { localRepo.addTask(it); cacheRepo.addTask(it) }
                remote
            } catch (e: Exception) {
                val local = localRepo.getTasks()
                local.forEach { cacheRepo.addTask(it) }
                local
            }
        } else {
            val local = localRepo.getTasks()
            local.forEach { cacheRepo.addTask(it) }
            local
        }
    }

    override suspend fun updateTask(task: Task) {
        cacheRepo.updateTask(task)
        localRepo.updateTask(task)
        if (networkHelper.isNetworkAvailable()) {
            try { remoteRepo.updateTask(task) } catch (e: Exception) {}
        }
    }

    override suspend fun deleteTask(taskId: String) {
        cacheRepo.deleteTask(taskId)
        localRepo.deleteTask(taskId)
        if (networkHelper.isNetworkAvailable()) {
            try { remoteRepo.deleteTask(taskId) } catch (e: Exception) {}
        }
    }
}

    // override suspend fun updateTask(task: Task) {}
    // override suspend fun deleteTask(taskId: String) {}
