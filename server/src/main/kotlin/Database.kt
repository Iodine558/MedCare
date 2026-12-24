package com.example

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import io.ktor.server.config.ApplicationConfig
import java.sql.Connection
import java.sql.ResultSet
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

class Database(private val dataSource: HikariDataSource) : AutoCloseable {
    fun <T> query(block: (Connection) -> T): T =
        dataSource.connection.use(block)

    override fun close() {
        dataSource.close()
    }

    fun <T> transaction(block: (Connection) -> T): T =
        query { connection ->
            val previousAutoCommit = connection.autoCommit
            connection.autoCommit = false
            try {
                val value = block(connection)
                connection.commit()
                value
            } catch (exception: Exception) {
                connection.rollback()
                throw exception
            } finally {
                connection.autoCommit = previousAutoCommit
            }
        }

    companion object {
        fun from(config: ApplicationConfig): Database {
            val jdbcUrl = config.propertyOrNull("database.jdbcUrl")?.getString()
                ?: System.getenv("MEDCARE_JDBC_URL")
                ?: error(
                    "MEDCARE_JDBC_URL is not configured. " +
                        "Set it to the PostgreSQL JDBC connection string before starting the API."
                )
            val hikariConfig = HikariConfig().apply {
                this.jdbcUrl = jdbcUrl
                driverClassName = config.propertyOrNull("database.driver")?.getString()
                    ?: if (jdbcUrl.startsWith("jdbc:postgresql:")) "org.postgresql.Driver"
                    else "com.microsoft.sqlserver.jdbc.SQLServerDriver"
                (config.propertyOrNull("database.username")?.getString()
                    ?: System.getenv("MEDCARE_DB_USER"))?.let { username = it }
                (config.propertyOrNull("database.password")?.getString()
                    ?: System.getenv("MEDCARE_DB_PASSWORD"))?.let { password = it }
                maximumPoolSize = 5
                initializationFailTimeout = -1
            }
            return Database(HikariDataSource(hikariConfig))
        }
    }

}

fun ResultSet.optionalString(column: String): String? =
    if (hasColumn(column)) getString(column)?.takeIf { !wasNull() } else null

fun ResultSet.optionalLong(column: String): Long? =
    if (!hasColumn(column)) null
    else getLong(column).let { if (wasNull()) null else it }

fun ResultSet.optionalInt(column: String): Int? =
    if (!hasColumn(column)) null
    else getInt(column).let { if (wasNull()) null else it }

fun ResultSet.isoDateTime(column: String): String? =
    if (!hasColumn(column)) null
    else getTimestamp(column)?.toLocalDateTime()?.format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)

fun ResultSet.optionalDouble(column: String): Double? =
    if (!hasColumn(column)) null
    else getDouble(column).let { if (wasNull()) null else it }

private fun ResultSet.hasColumn(column: String): Boolean =
    (1..metaData.columnCount).any { metaData.getColumnLabel(it).equals(column, ignoreCase = true) }
