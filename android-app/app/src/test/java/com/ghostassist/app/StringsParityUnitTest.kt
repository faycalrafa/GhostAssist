package com.ghostassist.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class StringsParityUnitTest {

    private val resDir: File by lazy {
        val candidates = listOf(
            File("src/main/res"),
            File("app/src/main/res"),
            File("android-app/app/src/main/res")
        )
        candidates.firstOrNull { it.isDirectory }
            ?: error("Could not locate src/main/res from working dir: ${File(".").absolutePath}")
    }

    private fun parseLocaleDir(dirName: String): Pair<Map<String, String>, Map<String, List<String>>> {
        val dir = File(resDir, dirName)
        assertTrue("Missing locale directory: ${dir.path}", dir.isDirectory)
        val xmlFiles = dir.listFiles { f -> f.isFile && f.extension == "xml" && f.name.contains("strings") }
            ?.sortedBy { it.name }
            .orEmpty()
        assertTrue("No strings XML files found in ${dir.path}", xmlFiles.isNotEmpty())

        val strings = linkedMapOf<String, String>()
        val arrays = linkedMapOf<String, List<String>>()
        val factory = DocumentBuilderFactory.newInstance()

        for (file in xmlFiles) {
            val doc = factory.newDocumentBuilder().parse(file)
            val root = doc.documentElement
            val nodes = root.childNodes
            for (i in 0 until nodes.length) {
                val node = nodes.item(i)
                if (node !is Element) continue
                val name = node.getAttribute("name")
                when (node.tagName) {
                    "string" -> {
                        assertTrue("Blank string name in ${file.path}", name.isNotBlank())
                        assertTrue("Duplicate <string name=\"$name\"> in $dirName", name !in strings)
                        strings[name] = node.textContent
                    }
                    "string-array" -> {
                        assertTrue("Blank string-array name in ${file.path}", name.isNotBlank())
                        assertTrue("Duplicate <string-array name=\"$name\"> in $dirName", name !in arrays)
                        val itemNodes = node.getElementsByTagName("item")
                        val items = buildList {
                            for (j in 0 until itemNodes.length) {
                                add(itemNodes.item(j).textContent)
                            }
                        }
                        arrays[name] = items
                    }
                }
            }
        }
        return strings to arrays
    }

    @Test
    fun enFrArStringsAndArraysHaveFullParityAndNoBlanks() {
        val (enStrings, enArrays) = parseLocaleDir("values")
        val (frStrings, frArrays) = parseLocaleDir("values-fr")
        val (arStrings, arArrays) = parseLocaleDir("values-ar")

        assertTrue("EN strings should not be empty", enStrings.isNotEmpty())
        assertTrue("EN string-arrays should not be empty", enArrays.isNotEmpty())

        // Key set parity
        assertEquals("FR <string> keys must match EN exactly", enStrings.keys, frStrings.keys)
        assertEquals("AR <string> keys must match EN exactly", enStrings.keys, arStrings.keys)
        assertEquals("FR <string-array> keys must match EN exactly", enArrays.keys, frArrays.keys)
        assertEquals("AR <string-array> keys must match EN exactly", enArrays.keys, arArrays.keys)

        // Zero blank values across all locales
        for ((locale, map) in listOf("values" to enStrings, "values-fr" to frStrings, "values-ar" to arStrings)) {
            for ((key, value) in map) {
                assertTrue("Blank <string name=\"$key\"> in $locale", value.isNotBlank())
            }
        }
        for ((locale, map) in listOf("values" to enArrays, "values-fr" to frArrays, "values-ar" to arArrays)) {
            for ((key, items) in map) {
                assertTrue("Empty <string-array name=\"$key\"> in $locale", items.isNotEmpty())
                items.forEachIndexed { idx, item ->
                    assertTrue("Blank item[$idx] in <string-array name=\"$key\"> in $locale", item.isNotBlank())
                }
                assertEquals(
                    "Array length mismatch for <string-array name=\"$key\"> in $locale",
                    enArrays.getValue(key).size,
                    items.size
                )
            }
        }
    }
}
