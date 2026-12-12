package com.music.muse

import com.music.muse.ui.components.SUPPORTED_LANGUAGES
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Guards formatted resources against locale-specific crashes and malformed output.
 *
 * Android's LocaleStringsTest checks Android key coverage. Compose resources have a
 * separate catalogue, so this test checks format arguments in both catalogues without
 * treating an intentional English fallback as a translation.
 */
class LocaleResourceQualityTest {

    private val projectRoot: File = generateSequence(File(".").canonicalFile) { it.parentFile }
        .first { root ->
            File(root, "app/src/main/res").isDirectory &&
                File(root, "sharedUi/src/commonMain/composeResources").isDirectory
        }
    private val androidRes = File(projectRoot, "app/src/main/res")
    private val composeRes = File(projectRoot, "sharedUi/src/commonMain/composeResources")

    private val placeholderPattern =
        Regex("%(\\d+\\$)?[-#+0,(<]*\\d*(?:\\.\\d+)?[a-zA-Z]")

    private fun parse(file: File) = DocumentBuilderFactory.newInstance().apply {
        setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        setFeature("http://xml.org/sax/features/external-general-entities", false)
        setFeature("http://xml.org/sax/features/external-parameter-entities", false)
    }.newDocumentBuilder().parse(file)

    private fun resources(file: File): Map<String, String> {
        val document = parse(file)
        val result = mutableMapOf<String, String>()
        for (tagName in listOf("string", "plurals", "string-array")) {
            val nodes = document.getElementsByTagName(tagName)
            for (index in 0 until nodes.length) {
                val element = nodes.item(index) as Element
                if (element.getAttribute("translatable") == "false") continue
                val name = element.getAttribute("name")
                if (name.isNotBlank()) result[name] = element.textContent.orEmpty()
            }
        }
        return result
    }

    private fun placeholderSignature(value: String): List<String> =
        // A plural resource can repeat the same argument in different quantity
        // forms; compare the argument types, not how many plural forms a locale has.
        // Excluding the space flag also avoids reading ordinary text such as
        // "100% of" as a printf conversion.
        placeholderPattern.findAll(value).map { it.value }.distinct().sorted().toList()

    @Test
    fun localizedResourcesPreserveBaseFormatArguments() {
        val locales = SUPPORTED_LANGUAGES.map { it.tag }.filter { it != "en" }
        val failures = mutableListOf<String>()

        for (tag in locales) {
            val qualifier = LocaleStringsTest.tagToQualifier(tag)
            val layers = listOf(
                "Android" to androidRes,
                "Compose" to composeRes,
            )
            for ((layer, root) in layers) {
                val baseFile = File(root, "values/strings.xml")
                val localeFile = File(root, "values-$qualifier/strings.xml")
                if (!baseFile.isFile || !localeFile.isFile) {
                    failures += "$layer/$tag: missing ${if (!baseFile.isFile) baseFile.path else localeFile.path}"
                    continue
                }

                val base = resources(baseFile)
                val localized = resources(localeFile)
                for ((key, sourceValue) in base) {
                    val translatedValue = localized[key] ?: continue
                    val expected = placeholderSignature(sourceValue)
                    val actual = placeholderSignature(translatedValue)
                    if (expected != actual) {
                        failures += "$layer/$tag/$key: expected $expected, found $actual"
                    }
                }
            }
        }

        assertTrue(
            "Localized format arguments must match their English source. " +
                "Missing keys are reported by LocaleStringsTest for Android; Compose may " +
                "intentionally fall back to English until its catalogue is translated.\n" +
                failures.joinToString("\n"),
            failures.isEmpty(),
        )
    }
}
