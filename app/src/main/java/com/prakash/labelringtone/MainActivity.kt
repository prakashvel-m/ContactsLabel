package com.prakash.labelringtone

import android.Manifest
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.ContactsContract
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.ListView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

data class ContactGroup(val id: Long, val title: String, val accountName: String)

class MainActivity : AppCompatActivity() {

    private lateinit var groupListView: ListView
    private val groups = mutableListOf<ContactGroup>()
    private var selectedGroup: ContactGroup? = null

    private val requestPermissions =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { perms ->
            if (perms.values.all { it }) {
                loadContactLabels()
            } else {
                Toast.makeText(this, "Contacts permission is required", Toast.LENGTH_LONG).show()
            }
        }

    private val ringtonePicker =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                val uri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
                }
                selectedGroup?.let { group ->
                    val count = applyRingtoneToGroup(group.id, uri?.toString())
                    Toast.makeText(this, "Updated $count contacts in '${group.title}'", Toast.LENGTH_LONG).show()
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        groupListView = findViewById(R.id.groupListView)
        groupListView.setOnItemClickListener { _, _, position, _ ->
            selectedGroup = groups[position]
        }

        findViewById<Button>(R.id.btnPickRingtone).setOnClickListener {
            if (selectedGroup == null) {
                Toast.makeText(this, "Select a label first", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_RINGTONE)
                putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Ringtone for ${selectedGroup?.title}")
                putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
            }
            ringtonePicker.launch(intent)
        }

        findViewById<Button>(R.id.btnResetRingtone).setOnClickListener {
            selectedGroup?.let { group ->
                val count = applyRingtoneToGroup(group.id, null)
                Toast.makeText(this, "Reset $count contacts in '${group.title}'", Toast.LENGTH_LONG).show()
            } ?: Toast.makeText(this, "Select a label first", Toast.LENGTH_SHORT).show()
        }

        val readOk = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
        val writeOk = ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_CONTACTS) == PackageManager.PERMISSION_GRANTED
        if (readOk && writeOk) {
            loadContactLabels()
        } else {
            requestPermissions.launch(arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS))
        }
    }

    private fun loadContactLabels() {
        groups.clear()
        contentResolver.query(
            ContactsContract.Groups.CONTENT_URI,
            arrayOf(
                ContactsContract.Groups._ID,
                ContactsContract.Groups.TITLE,
                ContactsContract.Groups.ACCOUNT_NAME,
                ContactsContract.Groups.DELETED
            ),
            "${ContactsContract.Groups.DELETED} = 0 AND ${ContactsContract.Groups.ACCOUNT_TYPE} = ?",
            arrayOf("com.google"),
            "${ContactsContract.Groups.TITLE} ASC"
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow(ContactsContract.Groups._ID)
            val titleIdx = cursor.getColumnIndexOrThrow(ContactsContract.Groups.TITLE)
            val accIdx = cursor.getColumnIndexOrThrow(ContactsContract.Groups.ACCOUNT_NAME)
            while (cursor.moveToNext()) {
                val title = cursor.getString(titleIdx) ?: continue
                groups.add(ContactGroup(cursor.getLong(idIdx), title, cursor.getString(accIdx) ?: "Google"))
            }
        }
        val labels = groups.map { "${it.title} (${it.accountName})" }
        groupListView.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_single_choice, labels)
    }

    private fun applyRingtoneToGroup(groupId: Long, ringtoneUri: String?): Int {
        val ids = mutableSetOf<Long>()
        contentResolver.query(
            ContactsContract.Data.CONTENT_URI,
            arrayOf(ContactsContract.Data.CONTACT_ID),
            "${ContactsContract.Data.MIMETYPE} = ? AND ${ContactsContract.CommonDataKinds.GroupMembership.GROUP_ROW_ID} = ?",
            arrayOf(ContactsContract.CommonDataKinds.GroupMembership.CONTENT_ITEM_TYPE, groupId.toString()),
            null
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow(ContactsContract.Data.CONTACT_ID)
            while (cursor.moveToNext()) {
                ids.add(cursor.getLong(idIdx))
            }
        }

        val values = ContentValues().apply {
            if (ringtoneUri != null) {
                put(ContactsContract.Contacts.CUSTOM_RINGTONE, ringtoneUri)
            } else {
                putNull(ContactsContract.Contacts.CUSTOM_RINGTONE)
            }
        }

        return ids.sumOf { id ->
            contentResolver.update(
                Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_URI, id.toString()),
                values,
                null,
                null
            )
        }
    }
}
