package com.example

import io.ktor.server.application.Application

fun Application.rootModule() {
    configureStatusPages()
    configureSerialization()
    configureSecurity()
    val database = Database.from(environment.config)
    val notifications = NotificationService(database, environment.log)
    environment.monitor.subscribe(io.ktor.server.application.ApplicationStopped) {
        notifications.close()
        database.close()
    }
    configureAuth(database)
    configureRouting(database, notifications = notifications)
    notifications.start()
}
