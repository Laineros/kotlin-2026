package com.levchenkolm.application

import com.levchenkolm.auth.api.authRoutes
import com.levchenkolm.auth.data.PostgresUserRepository
import com.levchenkolm.auth.security.AdminBootstrapSettings
import com.levchenkolm.auth.security.BCryptPasswordHasher
import com.levchenkolm.auth.security.JwtSettings
import com.levchenkolm.auth.security.JwtTokenService
import com.levchenkolm.auth.service.AuthService
import com.levchenkolm.infrastructure.database.DatabaseConnection
import com.levchenkolm.infrastructure.database.DatabaseSettings
import com.levchenkolm.notifications.api.notificationRoutes
import com.levchenkolm.notifications.service.TaskNotificationHub
import com.levchenkolm.tasks.api.taskRoutes
import com.levchenkolm.tasks.data.PostgresTaskRepository
import com.levchenkolm.tasks.service.TaskService
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopped
import io.ktor.server.application.ApplicationStopping
import io.ktor.server.response.respond
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import kotlinx.coroutines.runBlocking

fun Application.module() {
    val tokens = JwtTokenService(JwtSettings.from(environment.config))
    val admin = AdminBootstrapSettings.from(environment.config)
    val connection = DatabaseConnection.open(DatabaseSettings.from(environment.config))
    try {
        initializeDatabaseSchema(connection.database)
        configureSerialization()
        configureErrors()
        configureRequestLogging()
        configureWebSockets()

        val users = PostgresUserRepository(connection.database)
        val authService = AuthService(users, BCryptPasswordHasher())
        if (admin != null) {
            runBlocking { authService.bootstrapAdmin(admin.login, admin.password) }
        }
        val notifications = TaskNotificationHub()
        val taskService = TaskService(PostgresTaskRepository(connection.database), notifications)
        configureAuthentication(tokens, users)

        routing {
            get("/") {
                call.respond(mapOf("name" to "Task API", "checkpoint" to "KT4"))
            }
            authRoutes(authService, tokens, JWT_AUTH)
            taskRoutes(taskService, JWT_AUTH)
            notificationRoutes(notifications, users, JWT_AUTH)
            documentationRoutes()
        }
        monitor.subscribe(ApplicationStopped) { connection.close() }
        monitor.subscribe(ApplicationStopping) { notifications.close() }
    } catch (cause: Exception) {
        connection.close()
        throw cause
    }
}
