package com.example.system

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import androidx.core.content.ContextCompat

data class CalendarEventItem(
    val id: Long,
    val title: String,
    val beginMillis: Long,
    val endMillis: Long,
    val location: String
)

data class ContactMatch(
    val name: String,
    val phone: String
)

object CalendarContactsEngine {
    fun getUpcomingEvents(context: Context, limit: Int = 12): Result<List<CalendarEventItem>> {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            return Result.failure(SecurityException("Permiso de calendario no concedido."))
        }
        val now = System.currentTimeMillis()
        val projection = arrayOf(
            CalendarContract.Events._ID,
            CalendarContract.Events.TITLE,
            CalendarContract.Events.DTSTART,
            CalendarContract.Events.DTEND,
            CalendarContract.Events.EVENT_LOCATION
        )
        val selection = "${CalendarContract.Events.DTSTART} >= ?"
        val args = arrayOf(now.toString())
        val sort = "${CalendarContract.Events.DTSTART} ASC"
        val items = mutableListOf<CalendarEventItem>()
        return runCatching {
            context.contentResolver.query(
                CalendarContract.Events.CONTENT_URI,
                projection,
                selection,
                args,
                sort
            )?.use { cursor ->
                while (cursor.moveToNext() && items.size < limit) {
                    val id = cursor.getLong(0)
                    val title = cursor.getString(1).orEmpty()
                    val start = cursor.getLong(2)
                    val end = cursor.getLong(3)
                    val location = cursor.getString(4).orEmpty()
                    if (title.isNotBlank()) {
                        items.add(CalendarEventItem(id, title, start, end, location))
                    }
                }
            }
            items
        }
    }

    fun searchContacts(context: Context, query: String, limit: Int = 10): Result<List<ContactMatch>> {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            return Result.failure(SecurityException("Permiso de contactos no concedido."))
        }
        val clean = query.trim()
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        val selection = if (clean.isBlank()) null else "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?"
        val args = if (clean.isBlank()) null else arrayOf("%$clean%")
        val out = linkedMapOf<String, ContactMatch>()
        return runCatching {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                selection,
                args,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
            )?.use { cursor ->
                while (cursor.moveToNext() && out.size < limit) {
                    val name = cursor.getString(0)?.trim().orEmpty()
                    val phone = cursor.getString(1)?.trim().orEmpty()
                    if (name.isNotBlank() && phone.isNotBlank()) {
                        out.putIfAbsent("$name|$phone", ContactMatch(name, phone))
                    }
                }
            }
            out.values.toList()
        }
    }

    fun openDialer(context: Context, phone: String): Result<String> {
        val clean = phone.filter { it.isDigit() || it == '+' }
        if (clean.isBlank()) return Result.failure(IllegalArgumentException("Número inválido."))
        return runCatching {
            val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$clean")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            "Marcador abierto con $clean."
        }
    }

    fun openSmsComposer(context: Context, phone: String, message: String): Result<String> {
        val clean = phone.filter { it.isDigit() || it == '+' }
        if (clean.isBlank()) return Result.failure(IllegalArgumentException("Número inválido."))
        return runCatching {
            val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$clean")).apply {
                putExtra("sms_body", message)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            "Borrador SMS abierto para $clean."
        }
    }

    fun setSystemAlarm(context: Context, hour: Int, minute: Int, label: String): Result<String> {
        return runCatching {
            val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, hour.coerceIn(0, 23))
                putExtra(AlarmClock.EXTRA_MINUTES, minute.coerceIn(0, 59))
                putExtra(AlarmClock.EXTRA_MESSAGE, label.ifBlank { "Alarma de C.A.P.I.T.A.I.N." })
                putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            String.format("Alarma configurada para las %02d:%02d.", hour.coerceIn(0, 23), minute.coerceIn(0, 59))
        }
    }

    fun startSystemTimer(context: Context, seconds: Int, label: String): Result<String> {
        val safeSec = seconds.coerceIn(1, 86_400)
        return runCatching {
            val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
                putExtra(AlarmClock.EXTRA_LENGTH, safeSec)
                putExtra(AlarmClock.EXTRA_MESSAGE, label.ifBlank { "Temporizador" })
                putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            "Temporizador iniciado por $safeSec segundos."
        }
    }
}
