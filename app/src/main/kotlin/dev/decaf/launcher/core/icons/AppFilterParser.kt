package dev.decaf.launcher.core.icons

import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.nio.charset.StandardCharsets
import javax.xml.parsers.SAXParserFactory

object AppFilterParser {

    fun parse(xml: String): AppFilterMap {
        val cleaned = xml.trimStart('\uFEFF').trim()
        if (cleaned.isEmpty()) return AppFilterMap.EMPTY
        return ByteArrayInputStream(cleaned.toByteArray(StandardCharsets.UTF_8)).use { stream ->
            parse(stream)
        }
    }

    fun parse(inputStream: InputStream): AppFilterMap {
        val collector = Collector()
        runCatching {
            val factory = SAXParserFactory.newInstance().apply {
                isNamespaceAware = false
                runCatching {
                    setFeature("http://xml.org/sax/features/external-general-entities", false)
                }
                runCatching {
                    setFeature("http://xml.org/sax/features/external-parameter-entities", false)
                }
                runCatching {
                    setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
                }
            }
            val parser = factory.newSAXParser()
            parser.parse(
                inputStream,
                object : DefaultHandler() {
                    override fun startElement(
                        uri: String?,
                        localName: String?,
                        qName: String?,
                        attributes: Attributes?,
                    ) {
                        if (attributes == null) return
                        val tag = (qName ?: localName).orEmpty().lowercase()
                        when (tag) {
                            "item" -> {
                                val component = attributes.getValue("component")
                                val drawable = attributes.getValue("drawable")
                                collector.addItem(component, drawable)
                            }
                            "iconback" -> {
                                for (i in 0 until attributes.length) {
                                    collector.addIconBack(attributes.getValue(i))
                                }
                            }
                            "iconmask" -> {
                                val img = attributes.getValue("img1") ?: attributes.getValue("img")
                                collector.setIconMask(img)
                            }
                            "iconupon" -> {
                                val img = attributes.getValue("img1") ?: attributes.getValue("img")
                                collector.setIconUpon(img)
                            }
                            "scale" -> {
                                collector.setScale(attributes.getValue("factor"))
                            }
                        }
                    }
                },
            )
        }
        return collector.build()
    }

    fun parseXmlPullParser(parser: XmlPullParser): AppFilterMap {
        val collector = Collector()
        runCatching {
            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT) {
                if (eventType == XmlPullParser.START_TAG) {
                    when (parser.name.orEmpty().lowercase()) {
                        "item" -> {
                            val component = parser.getAttributeValue(null, "component")
                            val drawable = parser.getAttributeValue(null, "drawable")
                            collector.addItem(component, drawable)
                        }
                        "iconback" -> {
                            for (i in 0 until parser.attributeCount) {
                                collector.addIconBack(parser.getAttributeValue(i))
                            }
                        }
                        "iconmask" -> {
                            val img = parser.getAttributeValue(null, "img1")
                                ?: parser.getAttributeValue(null, "img")
                            collector.setIconMask(img)
                        }
                        "iconupon" -> {
                            val img = parser.getAttributeValue(null, "img1")
                                ?: parser.getAttributeValue(null, "img")
                            collector.setIconUpon(img)
                        }
                        "scale" -> {
                            collector.setScale(parser.getAttributeValue(null, "factor"))
                        }
                    }
                }
                eventType = parser.next()
            }
        }
        return collector.build()
    }

    private class Collector {
        private val map = LinkedHashMap<String, String>()
        private val iconBacks = ArrayList<String>()
        private var iconMask: String? = null
        private var iconUpon: String? = null
        private var scaleFactor: Float = 1.0f

        fun addItem(rawComponent: String?, rawDrawable: String?) {
            val componentKey = rawComponent?.let(AppFilterMap::normalizeComponentString) ?: return
            val drawableName = normalizeDrawableName(rawDrawable) ?: return
            map[componentKey] = drawableName
        }

        fun addIconBack(rawDrawable: String?) {
            val name = normalizeDrawableName(rawDrawable) ?: return
            iconBacks += name
        }

        fun setIconMask(rawDrawable: String?) {
            normalizeDrawableName(rawDrawable)?.let { iconMask = it }
        }

        fun setIconUpon(rawDrawable: String?) {
            normalizeDrawableName(rawDrawable)?.let { iconUpon = it }
        }

        fun setScale(rawFactor: String?) {
            val parsed = rawFactor?.trim()?.toFloatOrNull() ?: return
            if (parsed.isFinite()) {
                scaleFactor = parsed.coerceIn(0.3f, 2.0f)
            }
        }

        fun build(): AppFilterMap = AppFilterMap(
            componentToDrawable = map.toMap(),
            iconBackNames = iconBacks.toList(),
            iconMaskName = iconMask,
            iconUponName = iconUpon,
            scaleFactor = scaleFactor,
        )

        private fun normalizeDrawableName(raw: String?): String? {
            val cleaned = raw?.trim()?.removePrefix("@drawable/")?.trim().orEmpty()
            return cleaned.ifEmpty { null }
        }
    }
}
