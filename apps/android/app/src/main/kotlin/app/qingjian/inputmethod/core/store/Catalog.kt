package app.qingjian.inputmethod.core.store

import app.qingjian.inputmethod.core.Native
import org.json.JSONArray

/** Core 编进程序的面板目录，第一次打开面板时从 Rust 取一次，之后常驻。 */
object Catalog {
    const val SYMBOLS = "符号"
    const val EMOJI = "表情"

    /** 表情组里颜文字那一类：在面板顶上单独成一页。 */
    const val KAOMOJI = "颜文字"

    val sections: List<CatalogSection> by lazy {
        val json = runCatching { Native.panelCatalog() }.getOrNull() ?: return@lazy emptyList()
        val array = JSONArray(json)
        List(array.length()) { i ->
            val section = array.getJSONObject(i)
            val items = section.getJSONArray("items")
            CatalogSection(section.getString("group"), section.getString("name"), List(items.length(), items::getString))
        }
    }

    /** 五档肤色，浅到深；不能接肤色的返回空。 */
    fun skinTones(emoji: String): List<String> {
        val json = runCatching { Native.skinTones(emoji) }.getOrNull() ?: return emptyList()
        val array = JSONArray(json)
        return List(array.length(), array::getString)
    }

    fun group(group: String): List<CatalogSection> = sections.filter { it.group == group }
}
