@file:OptIn(ExperimentalForeignApi::class, DelicateCoroutinesApi::class, ExperimentalCoroutinesApi::class)

package com.isycat.emoshi.app

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.isycat.emoshi.picker.MenuItem
import gio.*
import kotlin.concurrent.Volatile
import kotlinx.cinterop.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.newSingleThreadContext

/**
 * emoshi on the person's D-Bus: its name there, which only one emoshi has, and its icon in the desktop's tray with a menu
 * (StatusNotifierItem and dbusmenu, which KDE, Xfce, Cinnamon, Ubuntu and others show; plain GNOME shows none). A thread
 * of its own answers the desktop, and hands what the person chose to the main thread.
 */
internal object Tray {
    private var connection: CPointer<GDBusConnection>? = null

    /** The menu as the desktop was last told of it: each item under a number of its own, which no later menu uses again. */
    @Volatile
    private var items: Map<Int, MenuItem> = emptyMap()

    @Volatile
    private var revision = 1
    private var onOpen: () -> Unit = {}

    /** Whether a tray shows the icon. */
    @Volatile
    var shown = false
        private set

    /** Whether the person's session has a D-Bus to be reached by. */
    val reachable: Boolean get() = connection != null

    /** Takes emoshi's name; false where another emoshi has it, which is then asked to open its preferences. */
    fun takeName(): Boolean {
        if (gio_load() == 0) return true
        connection = g_bus_get_sync(SESSION_BUS, null, null) ?: return true
        g_dbus_connection_set_exit_on_close(connection, 0)
        val taken = call("org.freedesktop.DBus", "/org/freedesktop/DBus", "org.freedesktop.DBus", "RequestName", "('$NAME', uint32 4)") { reply ->
            child(reply, 0) { g_variant_get_uint32(it) }
        }
        if (taken == null || taken == 1u) return true
        call(NAME, PATH, NAME, "Open", "()") {}
        return false
    }

    /** Shows the icon with [menu], now and whenever a tray starts; [onOpen] runs as another start of emoshi asks for this one. */
    fun show(menu: List<MenuItem>, onOpen: () -> Unit) {
        val connection = connection ?: return
        this.onOpen = onOpen
        number(menu)
        CoroutineScope(newSingleThreadContext("tray")).launch {
            val context = g_main_context_new()
            g_main_context_push_thread_default(context)
            serve(connection)
            while (true) g_main_context_iteration(context, 1)
        }
    }

    fun change(menu: List<MenuItem>) {
        if (connection == null) return
        number(menu)
        emit("/Menu", MENU, "LayoutUpdated", "(uint32 $revision, 0)")
    }

    private fun number(menu: List<MenuItem>) {
        val first = (items.keys.maxOrNull() ?: 0) + 1
        items = menu.withIndex().associate { (at, item) -> first + at to item }
        revision++
    }

    /** Answers for emoshi's objects from this thread on. */
    private fun serve(connection: CPointer<GDBusConnection>) {
        val node = g_dbus_node_info_new_for_xml(INTERFACES, null) ?: return
        val table = nativeHeap.alloc<GDBusInterfaceVTable>()
        table.called = staticCFunction { _, _, _, _, method, parameters, call, _ -> Tray.called(method!!.toKString(), parameters, call) }
        table.asked = staticCFunction { _, _, _, _, property, _, _ -> value(Tray.property(property!!.toKString())) }
        for ((path, name) in listOf("/StatusNotifierItem" to ITEM, "/Menu" to MENU, PATH to NAME)) {
            g_dbus_connection_register_object(connection, path, g_dbus_node_info_lookup_interface(node, name), table.ptr, null, null, null)
        }
        g_bus_watch_name_on_connection(
            connection, WATCHER, 0,
            staticCFunction { _, _, _, _ -> Tray.register() },
            staticCFunction { _, _, _ -> Tray.shown = false },
            null, null,
        )
    }

    /** Tells the desktop's tray of the icon. */
    private fun register() {
        val name = g_dbus_connection_get_unique_name(connection)?.toKString() ?: return
        shown = call(WATCHER, "/StatusNotifierWatcher", WATCHER, "RegisterStatusNotifierItem", "('$name',)") {} != null
    }

    private fun called(method: String, parameters: CPointer<GVariant>?, call: CPointer<GDBusMethodInvocation>?) {
        val answer = when (method) {
            // A desktop that shows no menu on the main button asks for this instead.
            "Activate", "Open" -> "()".also { onMain(onOpen) }
            "ContextMenu", "SecondaryActivate", "Scroll" -> "()"
            "GetLayout" -> "(uint32 $revision, ${if (child(parameters, 0) { g_variant_get_int32(it) } == 0) layout() else "(0, @a{sv} {}, @av [])"})"
            "GetGroupProperties" -> "(@a(ia{sv}) [${items.entries.joinToString { (id, item) -> "($id, ${described(item)})" }}],)"
            "GetProperty" -> "(<''>,)"
            "Event" -> "()".also { chosen(child(parameters, 0) { g_variant_get_int32(it) }, child(parameters, 1) { g_variant_get_string(it, null)?.toKString() }) }
            "EventGroup" -> {
                child(parameters, 0) { events ->
                    for (at in 0uL until g_variant_n_children(events)) child(events, at) { event ->
                        chosen(child(event, 0) { g_variant_get_int32(it) }, child(event, 1) { g_variant_get_string(it, null)?.toKString() })
                    }
                }
                "(@ai [],)"
            }
            "AboutToShow" -> "(false,)"
            "AboutToShowGroup" -> "(@ai [], @ai [])"
            else -> return g_dbus_method_invocation_return_dbus_error(call, "org.freedesktop.DBus.Error.UnknownMethod", method)
        }
        g_dbus_method_invocation_return_value(call, value(answer))
    }

    private fun chosen(id: Int, event: String?) {
        if (event == "clicked") items[id]?.onChoose?.let(::onMain)
    }

    /** The whole menu, as dbusmenu tells it: `(ia{sv}av)`. */
    private fun layout() =
        "(0, {'children-display': <'submenu'>}, @av [${items.entries.joinToString { (id, item) -> "<($id, ${described(item)}, @av [])>" }}])"

    // An underscore would mark a letter to press; doubled it is itself.
    private fun described(item: MenuItem) =
        "@a{sv} {'label': <${quoted(item.label.replace("_", "__"))}>, 'enabled': <${item.onChoose != null}>, 'visible': <true>}"

    private fun property(name: String): String = when (name) {
        "Category" -> "'ApplicationStatus'"
        "Id", "Title" -> "'emoshi'"
        "Status" -> "'Active'" // dbusmenu's own Status takes any word but "notice" as nothing to see.
        "IconPixmap" -> icon
        "ToolTip" -> "('', @a(iiay) [], 'emoshi', '')"
        "ItemIsMenu" -> "true"
        "Menu" -> "@o '/Menu'"
        "Version" -> "uint32 3"
        "TextDirection" -> "'ltr'"
        "IconThemePath" -> "@as []"
        else -> "''"
    }

    /** emoshi's mark at the sizes trays draw, each its pixels as ARGB from the first byte on: `a(iiay)`. */
    private val icon: String by lazy {
        listOf(22, 24, 32, 48, 64).joinToString(prefix = "@a(iiay) [", postfix = "]") { side ->
            val bitmap = ImageBitmap(side, side)
            val size = Size(side.toFloat(), side.toFloat())
            CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap), size) { with(Mark) { draw(size) } }
            val pixels = IntArray(side * side).also { bitmap.readPixels(it) }
            val bytes = pixels.joinToString { pixel -> (24 downTo 0 step 8).joinToString { "0x" + (pixel shr it and 0xFF).toString(16) } }
            "($side, $side, @ay [$bytes])"
        }
    }

    private fun emit(path: String, of: String, signal: String, parameters: String) {
        g_dbus_connection_emit_signal(connection, null, path, of, signal, value(parameters), null)
    }

    /** Calls [method] and has [read] read the reply; null where none came. */
    private fun <T> call(to: String, path: String, of: String, method: String, parameters: String, read: (CPointer<GVariant>) -> T): T? = memScoped {
        val error = alloc<CPointerVar<GError>>()
        val reply = g_dbus_connection_call_sync(connection, to, path, of, method, value(parameters), null, 0, ANSWERS_WITHIN, null, error.ptr)
        error.value?.let(::g_error_free)
        reply?.let { read(it).also { _ -> g_variant_unref(reply) } }
    }

    private fun <T> child(value: CPointer<GVariant>?, at: Int, read: (CPointer<GVariant>?) -> T): T = child(value, at.toULong(), read)
    private fun <T> child(value: CPointer<GVariant>?, at: ULong, read: (CPointer<GVariant>?) -> T): T {
        val child = g_variant_get_child_value(value, at)
        return read(child).also { g_variant_unref(child) }
    }

    /** [text], in GLib's notation, as a value for D-Bus. */
    private fun value(text: String): CPointer<GVariant>? = g_variant_parse(null, text, null, null, null)

    private fun quoted(text: String) = "'" + text.replace("\\", "\\\\").replace("'", "\\'") + "'"

    private const val NAME = "com.isycat.emoshi"
    private const val PATH = "/com/isycat/emoshi"
    private const val ITEM = "org.kde.StatusNotifierItem"
    private const val MENU = "com.canonical.dbusmenu"
    private const val WATCHER = "org.kde.StatusNotifierWatcher"

    /** GLib's G_BUS_TYPE_SESSION. */
    private const val SESSION_BUS = 2

    /** ms */
    private const val ANSWERS_WITHIN = 5_000

    private const val INTERFACES = """<node>
<interface name="$NAME"><method name="Open"/></interface>
<interface name="$ITEM">
<property name="Category" type="s" access="read"/><property name="Id" type="s" access="read"/><property name="Title" type="s" access="read"/>
<property name="Status" type="s" access="read"/><property name="IconName" type="s" access="read"/><property name="IconPixmap" type="a(iiay)" access="read"/>
<property name="ToolTip" type="(sa(iiay)ss)" access="read"/><property name="ItemIsMenu" type="b" access="read"/><property name="Menu" type="o" access="read"/>
<method name="Activate"><arg type="i" direction="in"/><arg type="i" direction="in"/></method>
<method name="SecondaryActivate"><arg type="i" direction="in"/><arg type="i" direction="in"/></method>
<method name="ContextMenu"><arg type="i" direction="in"/><arg type="i" direction="in"/></method>
<method name="Scroll"><arg type="i" direction="in"/><arg type="s" direction="in"/></method>
</interface>
<interface name="$MENU">
<property name="Version" type="u" access="read"/><property name="TextDirection" type="s" access="read"/><property name="Status" type="s" access="read"/><property name="IconThemePath" type="as" access="read"/>
<method name="GetLayout"><arg type="i" direction="in"/><arg type="i" direction="in"/><arg type="as" direction="in"/><arg type="u" direction="out"/><arg type="(ia{sv}av)" direction="out"/></method>
<method name="GetGroupProperties"><arg type="ai" direction="in"/><arg type="as" direction="in"/><arg type="a(ia{sv})" direction="out"/></method>
<method name="GetProperty"><arg type="i" direction="in"/><arg type="s" direction="in"/><arg type="v" direction="out"/></method>
<method name="Event"><arg type="i" direction="in"/><arg type="s" direction="in"/><arg type="v" direction="in"/><arg type="u" direction="in"/></method>
<method name="EventGroup"><arg type="a(isvu)" direction="in"/><arg type="ai" direction="out"/></method>
<method name="AboutToShow"><arg type="i" direction="in"/><arg type="b" direction="out"/></method>
<method name="AboutToShowGroup"><arg type="ai" direction="in"/><arg type="ai" direction="out"/><arg type="ai" direction="out"/></method>
<signal name="LayoutUpdated"><arg type="u"/><arg type="i"/></signal>
</interface>
</node>"""
}
