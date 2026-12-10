package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "deepseek_mcp_prefs")

class AppPreferencesRepository(private val context: Context) {

    private object Keys {
        val PATCH_CODE = stringPreferencesKey("inject_patch_code")
        val MCP_SERVERS = stringPreferencesKey("mcp_servers_json")
    }

    val patchCode: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[Keys.PATCH_CODE].orEmpty()
    }

    val servers: Flow<List<McpServerConfig>> = context.dataStore.data.map { prefs ->
        parseServers(prefs[Keys.MCP_SERVERS])
    }

    suspend fun savePatch(code: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.PATCH_CODE] = code
        }
    }

    suspend fun deletePatch() {
        context.dataStore.edit { prefs ->
            prefs.remove(Keys.PATCH_CODE)
        }
    }

    suspend fun saveServers(servers: List<McpServerConfig>) {
        val serialized = serializeServers(servers)
        context.dataStore.edit { prefs ->
            prefs[Keys.MCP_SERVERS] = serialized
        }
    }

    private fun serializeServers(servers: List<McpServerConfig>): String {
        val array = JSONArray()
        for (server in servers) {
            val obj = JSONObject()
                .put("id", server.id)
                .put("name", server.name)
                .put("url", server.url)
                .put("bearerToken", server.bearerToken)
                .put("permission", server.permission.name)
            array.put(obj)
        }
        return array.toString()
    }

    private fun parseServers(raw: String?): List<McpServerConfig> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList(array.length()) {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val permissionName = obj.optString("permission", ToolsPermission.ALWAYS_ALLOW_ALL.name)
                    val permission = ToolsPermission.entries.firstOrNull { it.name == permissionName }
                        ?: ToolsPermission.ALWAYS_ALLOW_ALL
                    add(
                        McpServerConfig(
                            id = obj.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
                            name = obj.optString("name"),
                            url = obj.optString("url"),
                            bearerToken = obj.optString("bearerToken"),
                            permission = permission,
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
