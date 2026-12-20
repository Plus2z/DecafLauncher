package dev.decaf.launcher.core.icons

import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.ext.DefaultHandler2
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.charset.StandardCharsets
import javax.xml.XMLConstants
import javax.xml.parsers.SAXParserFactory

object AppFilterParser {

    internal const val MAX_APPFILTER_BYTES = 4 * 1024 * 1024

    private const val FEATURE_DISALLOW_DOCTYPE_DECL =
        "http://apache.org/xml/features/disallow-doctype-decl"
    private const val FEATURE_EXTERNAL_GENERAL_ENTITIES =
        "http://xml.org/sax/features/external-general-entities"
    private const val FEATURE_EXTERNAL_PARAMETER_ENTITIES =
        "http://xml.org/sax/features/external-parameter-entities"
    private const val FEATURE_LOAD_EXTERNAL_DTD =
        "http://apache.org/xml/features/nonvalidating/load-external-dtd"
    private const val PROPERTY_LEXICAL_HANDLER =
        "http://xml.org/sax/properties/lexical-handler"
    private const val PROPERTY_DECLARATION_HANDLER =
        "http://xml.org/sax/properties/declaration-handler"

    fun parse(xml: String): AppFilterMap {
        val cleaned = xml.trimStart('\uFEFF').trim()
        if (cleaned.isEmpty() || cleaned.length > MAX_APPFILTER_BYTES) return AppFilterMap.EMPTY
        val bytes = cleaned.toByteArray(StandardCharsets.UTF_8)
        if (bytes.size > MAX_APPFILTER_BYTES) return AppFilterMap.EMPTY
        return ByteArrayInputStream(bytes).use { stream ->
            parse(stream)
        }
    }

    fun parse(inputStream: InputStream): AppFilterMap = parse(
        inputStream = inputStream,
        maxBytes = MAX_APPFILTER_BYTES,
        enableDisallowDoctypeFeature = true,
    )

    internal fun parse(
        inputStream: InputStream,
        maxBytes: Int = MAX_APPFILTER_BYTES,
        enableDisallowDoctypeFeature: Boolean = true,
    ): AppFilterMap {
        if (maxBytes <= 0) return AppFilterMap.EMPTY
        val collector = Collector()
        var rejected = false
        try {
            var doctypeFeatureEnabled = false
            val factory = SAXParserFactory.newInstance().apply {
                isNamespaceAware = false
                isValidating = false
                runCatching { isXIncludeAware = false }
                runCatching { setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true) }
                if (enableDisallowDoctypeFeature) {
                    doctypeFeatureEnabled = runCatching {
                        setFeature(FEATURE_DISALLOW_DOCTYPE_DECL, true)
                    }.isSuccess
                }
                runCatching { setFeature(FEATURE_EXTERNAL_GENERAL_ENTITIES, false) }
                runCatching { setFeature(FEATURE_EXTERNAL_PARAMETER_ENTITIES, false) }
                runCatching { setFeature(FEATURE_LOAD_EXTERNAL_DTD, false) }
            }
            val parser = factory.newSAXParser()
            val handler = object : DefaultHandler2() {
                override fun startDTD(name: String?, publicId: String?, systemId: String?) {
                    throw AppFilterSecurityException("DOCTYPE declarations are not allowed")
                }

                override fun internalEntityDecl(name: String?, value: String?) {
                    throw AppFilterSecurityException("DTD entity declarations are not allowed")
                }

                override fun externalEntityDecl(name: String?, publicId: String?, systemId: String?) {
                    throw AppFilterSecurityException("External DTD entity declarations are not allowed")
                }

                override fun resolveEntity(
                    name: String?,
                    publicId: String?,
                    baseURI: String?,
                    systemId: String?,
                ): InputSource {
                    throw AppFilterSecurityException("External entities are not allowed")
                }

                override fun resolveEntity(publicId: String?, systemId: String?): InputSource {
                    throw AppFilterSecurityException("External entities are not allowed")
                }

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
            }

            val xmlReader = parser.xmlReader
            xmlReader.contentHandler = handler
            xmlReader.dtdHandler = handler
            xmlReader.entityResolver = handler
            xmlReader.errorHandler = handler

            val lexicalHandlerRegistered = runCatching {
                xmlReader.setProperty(PROPERTY_LEXICAL_HANDLER, handler)
            }.isSuccess
            runCatching {
                xmlReader.setProperty(PROPERTY_DECLARATION_HANDLER, handler)
            }

            if (!doctypeFeatureEnabled && !lexicalHandlerRegistered) {
                return AppFilterMap.EMPTY
            }

            val boundedStream = BoundedInputStream(inputStream, maxBytes.toLong())
            xmlReader.parse(InputSource(boundedStream))
        } catch (t: Throwable) {
            if (isSecurityOrLimitFailure(t)) {
                rejected = true
            }
        }
        return if (rejected) AppFilterMap.EMPTY else collector.build()
    }

    private fun isSecurityOrLimitFailure(error: Throwable): Boolean {
        var current: Throwable? = error
        var depth = 0
        while (current != null && depth < 16) {
            if (current is AppFilterSecurityException || current is AppFilterLimitExceededException) {
                return true
            }
            val next = current.cause ?: (current as? SAXException)?.exception
            if (next === current) break
            current = next
            depth++
        }
        return false
    }

    private class AppFilterSecurityException(message: String) : SAXException(message)

    private class AppFilterLimitExceededException(message: String) : IOException(message)

    private class BoundedInputStream(
        input: InputStream,
        private val maxBytes: Long,
    ) : FilterInputStream(input) {
        private var totalRead: Long = 0L

        override fun read(): Int {
            val value = `in`.read()
            if (value != -1) {
                totalRead += 1L
                if (totalRead > maxBytes) {
                    throw AppFilterLimitExceededException("appfilter.xml exceeds $maxBytes byte limit")
                }
            }
            return value
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            val remaining = maxBytes - totalRead
            val toRead = minOf(len.toLong(), remaining + 1L).toInt()
            val count = `in`.read(b, off, toRead)
            if (count > 0) {
                totalRead += count.toLong()
                if (totalRead > maxBytes) {
                    throw AppFilterLimitExceededException("appfilter.xml exceeds $maxBytes byte limit")
                }
            }
            return count
        }

        override fun skip(n: Long): Long {
            if (n <= 0L) return 0L
            val remaining = maxBytes - totalRead
            val toSkip = minOf(n, remaining + 1L)
            val skipped = `in`.skip(toSkip)
            if (skipped > 0L) {
                totalRead += skipped
                if (totalRead > maxBytes) {
                    throw AppFilterLimitExceededException("appfilter.xml exceeds $maxBytes byte limit")
                }
            }
            return skipped
        }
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
