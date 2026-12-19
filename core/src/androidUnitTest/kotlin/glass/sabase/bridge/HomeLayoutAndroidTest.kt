package glass.sabase.bridge

import app.jigglass.glass.CommandManager
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Android ではホーム画面の配置を SDK のクラスを名前で引いて呼ぶ。
 * 本物の SDK（aar）のクラスを使い、CommandManager だけ記録する偽物にして確かめる。
 */
class HomeLayoutAndroidTest {
    private val pkg = "app.jigglass.glass.PacketCommandUtils"
    private val calls = mutableListOf<Pair<String, List<Any?>>>()
    private val homeLayout = MutableSharedFlow<Any>(replay = 1)

    private val cm = Proxy.newProxyInstance(
        javaClass.classLoader,
        arrayOf(CommandManager::class.java),
    ) { _, m, args ->
        if (m.name == "getHomeLayout") return@newProxyInstance homeLayout
        calls += m.name to (args?.toList() ?: emptyList())
        null
    } as CommandManager

    private fun enumOf(cls: String, name: String): Any =
        Class.forName("$pkg\$$cls").enumConstants.first { (it as Enum<*>).name == name }

    @Test
    fun sendsPlacementsAndTextWithSdkTypes() {
        sendHomeLayoutPlatform(cm, listOf(HomeLayoutPlacement("TIME", 10, 20, false)))
        sendHomeLayoutTextPlatform(cm, 3, "LARGE", 1, 2, 30, 40, "歩数 1234")
        val (m1, a1) = calls[0]
        assertEquals("sendHomeLayout", m1)
        val placement = (a1[0] as List<*>).single()!!
        assertEquals("$pkg\$HomeLayoutKey\$Placement", placement.javaClass.name)
        assertEquals(enumOf("HomeLayoutKey\$Element", "TIME"), placement.javaClass.getMethod("getElement").invoke(placement))
        assertEquals(listOf<Any?>(10, 20, false), listOf("getX", "getY", "getVisible").map { placement.javaClass.getMethod(it).invoke(placement) })
        assertEquals("sendHomeLayoutText" to listOf(3, enumOf("HomeLayoutKey\$TextFont", "LARGE"), 1, 2, 30, 40, "歩数 1234"), calls[1])
    }

    @Test
    fun unknownKeyFailsWithTheChoices() {
        val e = runCatching { sendHomeLayoutPlatform(cm, listOf(HomeLayoutPlacement("NOPE", 0, 0, true))) }.exceptionOrNull()
        assertEquals(true, e?.message?.contains("TIME"))
    }

    @Test
    fun homeLayoutEventHasTheSameShapeAsIos() = runTest {
        val i = Int::class.javaPrimitiveType
        val b = Boolean::class.javaPrimitiveType
        val element = Class.forName("$pkg\$HomeLayoutKey\$ElementState")
            .getConstructor(Class.forName("$pkg\$HomeLayoutKey\$Element"), b, b, i, i, i, i)
            .newInstance(enumOf("HomeLayoutKey\$Element", "BATTERY"), true, false, 5, 6, 7, 8)
        val text = Class.forName("$pkg\$HomeLayoutKey\$TextState")
            .getConstructor(i, Class.forName("$pkg\$HomeLayoutKey\$TextFont"), i, i, i, i)
            .newInstance(2, enumOf("HomeLayoutKey\$TextFont", "SMALL"), 1, 2, 3, 4)
        val layout = Class.forName("$pkg\$Response\$HomeLayout").constructors.single()
            .newInstance(listOf(element), listOf(text), emptyList<Any>(), null)
        val got = async { homeLayoutEvents(cm).first() }
        yield()
        homeLayout.emit(layout)
        val ev = got.await()
        assertEquals("homeLayout", ev.name)
        val p = ev.data["placements"]!!.jsonArray.single().jsonObject
        assertEquals("BATTERY", p["key"]!!.jsonPrimitive.content)
        assertEquals("5", p["x"]!!.jsonPrimitive.content)
        assertEquals("SMALL", ev.data["texts"]!!.jsonArray.single().jsonObject["font"]!!.jsonPrimitive.content)
        assertEquals("{}", ev.data["animation"].toString())
    }
}
