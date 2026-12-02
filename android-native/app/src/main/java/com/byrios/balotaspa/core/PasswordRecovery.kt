package com.byrios.balotaspa.core

import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

internal const val TEMPORARY_PASSWORD = "123456"
internal val recoveryCodePattern = Regex("[A-Za-z0-9_-]{22}")
internal const val PASSWORD_SERVICE_SETUP =
    "Sin las dos funciones oficiales desplegadas, esta opción no está disponible. Spark no permite desplegarlas. " +
        "Consulta al responsable del proyecto; la app no cambia el plan."

internal data class RecoveryReceipt(val code: String, val minutes: Int)

internal fun replacementPasswordError(password: String, confirmation: String): String? = when {
    password == TEMPORARY_PASSWORD -> "Elige una contraseña distinta de la temporal."
    password.trim().length < 6 || password.length > 128 -> "La contraseña debe tener entre 6 y 128 caracteres."
    password != confirmation -> "Las contraseñas no coinciden."
    else -> null
}

internal class PasswordRecovery {
    private val functions = FirebaseFunctions.getInstance("us-central1")

    suspend fun reset(targetId: String): RecoveryReceipt {
        val result = call("resetUserPassword", mapOf("userId" to targetId))
        val code = result["code"] as? String
        val minutes = (result["expiresInMinutes"] as? Number)?.toInt() ?: 0
        if (code == null || !recoveryCodePattern.matches(code) || minutes <= 0) {
            throw StoreException("El servidor no entregó el código privado. Solicita un nuevo restablecimiento.")
        }
        return RecoveryReceipt(code, minutes)
    }

    suspend fun complete(email: String, code: String, password: String) {
        call("completeTemporaryPasswordChange", mapOf(
            "email" to email, "temporaryPassword" to TEMPORARY_PASSWORD, "code" to code, "newPassword" to password,
        ))
    }

    private suspend fun call(name: String, data: Map<String, String>): Map<*, *> {
        val result = try {
            functions.getHttpsCallable(name).call(data).await().data as? Map<*, *>
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseFunctionsException) {
            throw StoreException(when (e.code) {
                FirebaseFunctionsException.Code.NOT_FOUND -> "Servicio no encontrado. $PASSWORD_SERVICE_SETUP"
                FirebaseFunctionsException.Code.FAILED_PRECONDITION, FirebaseFunctionsException.Code.ABORTED,
                FirebaseFunctionsException.Code.INVALID_ARGUMENT -> e.message ?: "El servidor rechazó la operación."
                FirebaseFunctionsException.Code.PERMISSION_DENIED -> "Tu cuenta no tiene permiso para esta acción."
                FirebaseFunctionsException.Code.UNAUTHENTICATED -> "Cierra sesión y vuelve a entrar con tu contraseña vigente."
                else -> "No se recibió confirmación. Verifica la conexión y pide al responsable que compruebe el despliegue de las funciones de contraseñas."
            })
        } catch (_: Exception) {
            throw StoreException("No se recibió confirmación. Comprueba la conexión y el servicio de contraseñas antes de reintentar.")
        }
        if (result?.get("ok") != true) throw StoreException("El servicio no confirmó el cambio de contraseña.")
        return result
    }
}
