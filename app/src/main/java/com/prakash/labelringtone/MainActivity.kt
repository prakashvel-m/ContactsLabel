package com.prakash.labelringtone

import android.Manifest
import android.accounts.AccountManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.ContactsContract
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.GridView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

data class LabelTile(
    val title: String,
    val groupIds: LongArray,
    val accountNames: Array<String>
)

class MainActivity : AppCompatActivity() {

    private lateinit var labelGridView: GridView
    private lateinit var btnGmailSignIn: Button
    private lateinit var tvSignedInAccount: TextView
    private val labelTiles = mutableListOf<LabelTile>()

    private val prefs by lazy { getSharedPreferences("contacts_label_prefs", Context.MODE_PRIVATE) }
    private var signedInEmail: String? = null

    private val requestPermissions =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { perms ->
            if (perms.values.all { it }) {
                loadLabelTiles()
            } else {
                Toast.makeText(this, "Contacts permission is required", Toast.LENGTH_LONG).show()
            }
        }

    private val accountPicker =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                val accountName = result.data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME)
                if (!accountName.isNullOrBlank()) {
                    signedInEmail = accountName
                    prefs.edit().putString("signed_in_email", accountName).apply()
                    updateAccountHeader()
                    loadLabelTiles()
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        labelGridView = findViewById(R.id.labelGridView)
        btnGmailSignIn = findViewById(R.id.btnGmailSignIn)
        tvSignedInAccount = findViewById(R.id.tvSignedInAccount)

        signedInEmail = prefs.getString("signed_in_email", null)
        updateAccountHeader()

        btnGmailSignIn.setOnClickListener {
            if (signedInEmail == null) {
                val intent = AccountManager.newChooseAccountIntent(
                    null,
                    null,
                    arrayOf("com.google"),
                    null,
                    null,
                    null,
                    null
                )
                accountPicker.launch(intent)
            } else {
                // Sign out / show all accounts
                signedInEmail = null
                prefs.edit().remove("signed_in_email").apply()
                updateAccountHeader()
                loadLabelTiles()
                Toast.makeText(this, "Signed out — showing all accounts", Toast.LENGTH_SHORT).show()
            }
        }

        labelGridView.setOnItemClickListener { _, _, position, _ ->
            val tile = labelTiles[position]
            val intent = Intent(this, LabelDetailActivity::class.java).apply {
                putExtra("LABEL_TITLE", tile.title)
                putExtra("GROUP_IDS", tile.groupIds)
                putExtra("ACCOUNT_NAMES", tile.accountNames)
            }
            startActivity(intent)
        }

        val readOk = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
        val writeOk = ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_CONTACTS) == PackageManager.PERMISSION_GRANTED
        if (readOk && writeOk) {
            loadLabelTiles()
        } else {
            requestPermissions.launch(arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS))
        }
    }

    private fun updateAccountHeader() {
        if (signedInEmail != null) {
            tvSignedInAccount.text = "Signed in: $signedInEmail"
            btnGmailSignIn.text = "Sign out"
        } else {
            tvSignedInAccount.text = "Showing all Google accounts"
            btnGmailSignIn.text = "Sign in Gmail"
        }
    }

    private fun loadLabelTiles() {
        labelTiles.clear()
        val grouped = linkedMapOf<String, MutableList<Pair<Long, String>>>()

        val selection = if (signedInEmail != null) {
            "${ContactsContract.Groups.DELETED} = 0 AND ${ContactsContract.Groups.ACCOUNT_TYPE} = ? AND ${ContactsContract.Groups.ACCOUNT_NAME} = ?"
        } else {
            "${ContactsContract.Groups.DELETED} = 0 AND ${ContactsContract.Groups.ACCOUNT_TYPE} = ?"
        }

        val selectionArgs = if (signedInEmail != null) {
            arrayOf("com.google", signedInEmail!!)
        } else {
            arrayOf("com.google")
        }

        contentResolver.query(
            ContactsContract.Groups.CONTENT_URI,
            arrayOf(
                ContactsContract.Groups._ID,
                ContactsContract.Groups.TITLE,
                ContactsContract.Groups.ACCOUNT_NAME,
                ContactsContract.Groups.DELETED,
                ContactsContract.Groups.GROUP_VISIBLE
            ),
            selection,
            selectionArgs,
            "${ContactsContract.Groups.TITLE} ASC"
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow(ContactsContract.Groups._ID)
            val titleIdx = cursor.getColumnIndexOrThrow(ContactsContract.Groups.TITLE)
            val accIdx = cursor.getColumnIndexOrThrow(ContactsContract.Groups.ACCOUNT_NAME)
            while (cursor.moveToNext()) {
                val title = cursor.getString(titleIdx)?.trim() ?: continue
                if (title.startsWith("System Group:")) continue
                val id = cursor.getLong(idIdx)
                val acc = cursor.getString(accIdx) ?: "Google"
                grouped.getOrPut(title) { mutableListOf() }.add(id to acc)
            }
        }

        for ((title, entries) in grouped) {
            val ids = entries.map { it.first }.toLongArray()
            val accounts = entries.map { it.second }.toTypedArray()
            labelTiles.add(LabelTile(title, ids, accounts))
        }

        labelGridView.adapter = object : BaseAdapter() {
            override fun getCount(): Int = labelTiles.size
            override fun getItem(position: Int): Any = labelTiles[position]
            override fun getItemId(position: Int): Long = position.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val view = convertView ?: LayoutInflater.from(this@MainActivity)
                    .inflate(R.layout.item_label_tile, parent, false)
                val tile = labelTiles[position]
                view.findViewById<TextView>(R.id.tvLabelName).text = tile.title
                val count = tile.accountNames.size
                view.findViewById<TextView>(R.id.tvAccountCount).text =
                    if (count == 1) "1 account" else "$count accounts"
                return view
            }
        }
    }
}
