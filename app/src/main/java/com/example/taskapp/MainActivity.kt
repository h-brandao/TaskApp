package com.example.taskapp

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 1. Configuração de Injeção de Dependência Manual
        val database = AppDatabase.getDatabase(this)
        val localRepo = LocalTaskRepository(database.taskDao())

        val retrofit = Retrofit.Builder()
            .baseUrl("https://jsonplaceholder.typicode.com/") // URL pública genérica de teste
            .addConverterFactory(GsonConverterFactory.create())
            .build()
        val apiService = retrofit.create(TaskApiService::class.java)

        val remoteRepo = RemoteTaskRepository(apiService)
        val cacheRepo = CacheTaskRepository()
        val networkHelper = NetworkHelperImpl(this)

        val repositoryManager = TaskRepositoryManager(localRepo, remoteRepo, cacheRepo, networkHelper)

        val factory = object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return TaskViewModel(repositoryManager) as T
            }
        }
        val viewModel = ViewModelProvider(this, factory)[TaskViewModel::class.java]

        // 2. Definindo a Interface do Usuário com Jetpack Compose
        setContent {
            MaterialTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    TaskScreen(viewModel)
                }
            }
        }
    }
}

// 3. A Tela Desenvolvida em Compose
@Composable
fun TaskScreen(viewModel: TaskViewModel) {
    val tasks by viewModel.tasks.collectAsState()

    // Estados para guardar o que o usuário está digitando nos campos
    var titleInput by remember { mutableStateOf("") }
    var descriptionInput by remember { mutableStateOf("") }

    Column(modifier = Modifier.padding(16.dp)) {

        Spacer(modifier = Modifier.height(48.dp))

        // Campo para digitar o Título
        OutlinedTextField(
            value = titleInput,
            onValueChange = { titleInput = it },
            label = { Text("Título da Tarefa") },
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
        )

        // Campo para digitar a Descrição
        OutlinedTextField(
            value = descriptionInput,
            onValueChange = { descriptionInput = it },
            label = { Text("Descrição da Tarefa") },
            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)
        )

        // Botão Adicionar que envia os dados digitados
        Button(
            onClick = {
                if (titleInput.isNotBlank()) {
                    viewModel.addTask(titleInput, descriptionInput)
                    // Limpa os campos após adicionar
                    titleInput = ""
                    descriptionInput = ""
                }
            },
            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)
        ) {
            Text("Adicionar Tarefa")
        }

        // Lista de Tarefas
        LazyColumn {
            items(tasks) { task ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
                ) {
                    // Row coloca os textos e o botão de apagar lado a lado
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        // Coluna com os textos (ocupa a maior parte do espaço)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(text = task.title, style = MaterialTheme.typography.titleLarge)
                            Text(text = task.description, style = MaterialTheme.typography.bodyMedium)
                        }

                        // Botão de lixeira para apagar a tarefa específica
                        IconButton(onClick = { viewModel.deleteTask(task.id) }) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Apagar Tarefa",
                                tint = MaterialTheme.colorScheme.error // Cor vermelha de erro
                            )
                        }
                    }
                }
            }
        }
    }
}