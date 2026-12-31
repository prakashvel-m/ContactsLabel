package com.prakash.labelringtone

import android.content.ContentValues
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.ContactsContract
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity

class LabelDetailActivity : AppCompatActivity() {

    private lateinit var emailListView: ListView
    private var labelTitle: String = ""
    private var groupIds: LongArray = longArrayOf()
    private var accountNames: Array<String> = emptyArray()

    private val ringtonePicker =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                val uri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
                }
                val selectedIds = getCheckedGroupIds()
                if (selectedIds.isEmpty()) {
                    Toast.makeText(this, "Select at least one email account", Toast.LENGTH_SHORT).show()
                    return@registerForActivityResult
                }
                val count = applyRingtoneToGroups(selectedIds, uri?.toString())
                Toast.makeText(this, "Updated $count contacts in '$labelTitle'", Toast.LENGTH_LONG).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_label_detail)

        labelTitle = intent.getStringExtra("LABEL_TITLE") ?: "Label"
        groupIds = intent.getLongArrayExtra("GROUP_IDS") ?: longArrayOf()
        accountNames = intent.getStringArrayExtra("ACCOUNT_NAMES") ?: emptyArray()

        findViewById<TextView>(R.id.tvDetailTitle).text = labelTitle

        emailListView = findViewById(R.id.emailCheckboxListView)
        emailListView.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_list_item_multiple_choice,
            accountNames
        )
        // Check all associated email accounts by default
        for (i in accountNames.indices) {
            emailListView.setItemChecked(i, true)
        }

        findViewById<Button>(R.id.btnPickRingtone).setOnClickListener {
            if (getCheckedGroupIds().isEmpty()) {
                Toast.makeText(this, "Check at least one email account first", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_RINGTONE)
                putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Ringtone for $labelTitle")
                putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
            }
            ringtonePicker.launch(intent)
        }

        findViewById<Button>(R.id.btnResetRingtone).setOnClickListener {
            val selectedIds = getCheckedGroupIds()
            if (selectedIds.isEmpty()) {
                Toast.makeText(this, "Check at least one email account first", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val count = applyRingtoneToGroups(selectedIds, null)
            Toast.makeText(this, "Reset $count contacts in '$labelTitle'", Toast.LENGTH_LONG).show()
        }
    }

    private fun getCheckedGroupIds(): List<Long> {
        val selected = mutableListOf<Long>()
        val checkedPositions = emailListView.checkedItemPositions
        for (i in groupIds.indices) {
            if (checkedPositions.get(i)) {
                selected.add(groupIds[i])
            }
        }
        return selected
    }

    private fun applyRingtoneToGroups(selectedGroupIds: List<Long>, ringtoneUri: String?): Int {
        val contactIds = mutableSetOf<Long>()
        for (groupId in selectedGroupIds) {
            contentResolver.query(
                ContactsContract.Data.CONTENT_URI,
                arrayOf(ContactsContract.Data.CONTACT_ID),
                "${ContactsContract.Data.MIMETYPE} = ? AND ${ContactsContract.CommonDataKinds.GroupMembership.GROUP_ROW_ID} = ?",
                arrayOf(ContactsContract.CommonDataKinds.GroupMembership.CONTENT_ITEM_TYPE, groupId.toString()),
                null
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(ContactsContract.Data.CONTACT_ID)
                while (cursor.moveToNext()) {
                    contactIds.add(cursor.getLong(idIdx))
                }
            }
        }

        val values = ContentValues().apply {
            if (ringtoneUri != null) {
                put(ContactsContract.Contacts.CUSTOM_RINGTONE, ringtoneUri)
            } else {
                putNull(ContactsContract.Contacts.CUSTOM_RINGTONE)
            }
        }

        return contactIds.sumOf { id ->
            contentResolver.update(
                Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_URI, id.toString()),
                values,
                null,
                null
            )
        }
    }
}
