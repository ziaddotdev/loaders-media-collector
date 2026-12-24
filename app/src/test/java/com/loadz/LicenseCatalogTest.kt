package com.loadz

import com.loadz.core.LicenseCatalog
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LicenseCatalogTest {

  private fun resolveRepoFile(relativePath: String): File {
    val candidates = listOf(
      File(relativePath),
      File("..", relativePath),
    )
    return candidates.firstOrNull { it.exists() }
      ?: error("Could not locate $relativePath from cwd=${File(".").absolutePath}")
  }

  private val catalogJson = Json { ignoreUnknownKeys = true }

  private fun loadCatalog(): LicenseCatalog {
    val file = resolveRepoFile("app/src/main/assets/licenses.json")
    return catalogJson.decodeFromString(file.readText(Charsets.UTF_8))
  }

  private fun parseStringKeys(xmlFile: File): Map<String, String> {
    val pattern = Regex("""<string\s+name="([^"]+)"[^>]*>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL)
    return pattern.findAll(xmlFile.readText(Charsets.UTF_8)).associate { match ->
      match.groupValues[1] to match.groupValues[2].trim()
    }
  }

  private fun parseActiveRuntimeLibAliases(gradleFile: File): Set<String> {
    val implRegex = Regex("""^\s*implementation\((?:platform\()?libs\.([a-zA-Z0-9_.]+)\)?\)""")
    return gradleFile.readLines(Charsets.UTF_8)
      .mapNotNull { line ->
        val match = implRegex.find(line) ?: return@mapNotNull null
        match.groupValues[1].replace('.', '-')
      }
      .toSet()
  }

  private fun parseVersionCatalogVersions(tomlFile: File): Map<String, String> {
    val versions = mutableMapOf<String, String>()
    val libVersionRefs = mutableMapOf<String, String>()
    var section = ""
    tomlFile.forEachLine(Charsets.UTF_8) { rawLine ->
      val line = rawLine.trim()
      if (line.isEmpty() || line.startsWith("#")) return@forEachLine
      if (line.startsWith("[") && line.endsWith("]")) {
        section = line.removeSurrounding("[", "]")
        return@forEachLine
      }
      when (section) {
        "versions" -> {
          val match = Regex("""^([a-zA-Z0-9_-]+)\s*=\s*"([^"]+)"""").find(line)
          if (match != null) versions[match.groupValues[1]] = match.groupValues[2]
        }
        "libraries" -> {
          val match = Regex("""^([a-zA-Z0-9_-]+)\s*=\s*\{.*version\.ref\s*=\s*"([^"]+)"""").find(line)
          if (match != null) libVersionRefs[match.groupValues[1]] = match.groupValues[2]
        }
      }
    }
    return libVersionRefs.mapNotNull { (alias, ref) ->
      versions[ref]?.let { alias to it }
    }.toMap()
  }

  @Test
  fun `bundled license texts exist and are non-empty`() {
    val enFile = resolveRepoFile("app/src/main/assets/LICENSE")
    val arFile = resolveRepoFile("app/src/main/assets/LICENSE-ar.md")

    val enText = enFile.readText(Charsets.UTF_8)
    val arText = arFile.readText(Charsets.UTF_8)

    assertTrue("English LICENSE must contain GPL-3.0 header", enText.contains("GNU GENERAL PUBLIC LICENSE"))
    assertTrue("English LICENSE must specify Version 3", enText.contains("Version 3, 29 June 2007"))
    assertTrue("Arabic LICENSE-ar.md must be non-empty", arText.length > 500)
  }

  @Test
  fun `licenses catalog covers all runtime dependencies and matches versions`() {
    val catalog = loadCatalog()
    assertEquals(listOf("engine", "app", "fonts"), catalog.sections.map { it.id })

    val allItems = catalog.sections.flatMap { it.items }
    assertTrue("Catalog must contain at least 27 entries", allItems.size >= 27)
    assertEquals(
      "Catalog item IDs must be unique",
      allItems.size,
      allItems.map { it.id }.toSet().size,
    )

    val recordedArtifacts = allItems.flatMap { it.artifacts }.toSet()
    val activeRuntimeLibs = parseActiveRuntimeLibAliases(resolveRepoFile("app/build.gradle.kts"))
    val missingLibs = activeRuntimeLibs - recordedArtifacts
    assertTrue(
      "Every runtime library in app/build.gradle.kts must be listed in licenses.json. Missing: $missingLibs",
      missingLibs.isEmpty(),
    )

    val tomlVersions = parseVersionCatalogVersions(resolveRepoFile("gradle/libs.versions.toml"))
    allItems.forEach { item ->
      assertTrue("URL must use HTTPS for ${item.id}: ${item.url}", item.url.startsWith("https://"))
      assertFalse("Badge must not be blank for ${item.id}", item.badge.isBlank())
      assertFalse("Licence must not be blank for ${item.id}", item.licence.isBlank())
      if (item.version != "BOM") {
        item.artifacts.forEach { alias ->
          val expectedVersion = tomlVersions[alias]
          if (expectedVersion != null) {
            assertEquals(
              "Version mismatch for $alias in ${item.id}",
              expectedVersion,
              item.version,
            )
          }
        }
      }
    }
  }

  @Test
  fun `every catalog string key exists in both English and Arabic strings`() {
    val catalog = loadCatalog()
    val enStrings = parseStringKeys(resolveRepoFile("app/src/main/res/values/strings.xml"))
    val arStrings = parseStringKeys(resolveRepoFile("app/src/main/res/values-ar/strings.xml"))

    val keysToCheck = catalog.sections.flatMap { it.items }.flatMap { item ->
      listOfNotNull(item.purpose, item.versionLabelKey)
    }

    keysToCheck.forEach { key ->
      assertTrue("Missing English string for key: $key", !enStrings[key].isNullOrBlank())
      assertTrue("Missing Arabic string for key: $key", !arStrings[key].isNullOrBlank())
    }
  }
}
