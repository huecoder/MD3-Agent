package dev.huecoder.md3agent.system.server

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.Process
import dev.huecoder.md3agent.App

class PhoneServerProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val caller = Binder.getCallingUid()
        if (method != CONNECT || (caller != Process.ROOT_UID && caller != Process.SHELL_UID)) return null
        val binder = extras?.getBinder(SERVER) ?: return null
        val app = context?.applicationContext as? App ?: return null
        val owner = app.container.phoneServer.accept(extras.getString(TOKEN), IPhoneServer.Stub.asInterface(binder)) ?: return null
        return Bundle().apply { putBinder(OWNER, owner) }
    }

    override fun query(uri: Uri, projection: Array<String>?, selection: String?, selectionArgs: Array<String>?, sortOrder: String?): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?): Int = 0

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<String>?): Int = 0

    companion object {
        const val CONNECT = "connect"
        const val TOKEN = "token"
        const val SERVER = "server"
        const val OWNER = "owner"
    }
}
