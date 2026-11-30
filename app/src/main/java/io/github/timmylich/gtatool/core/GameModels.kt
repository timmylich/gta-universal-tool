package io.github.timmylich.gtatool.core

import java.io.File

/**
 * Which TXD every model of the game uses (.ide files) and which textures it references (models in the IMG archives).
 * This is what decides on PC which picture a model shows: its own TXD first, then the parent TXDs (txdp).
 */
class GameModels {
  private val txdsOf = HashMap<String, LinkedHashSet<String>>()
  private val spelling = HashMap<String, LinkedHashSet<String>>()
  private val children = HashMap<String, LinkedHashSet<String>>()
  private val users = HashMap<String, HashSet<String>>()
  private val texSpelling = HashMap<String, LinkedHashSet<String>>()

  fun addIde(text: String) {
    var section: String? = null
    for (raw in text.lineSequence()) {
      val line = raw.substringBefore('#').trim()
      if (line.isEmpty()) continue
      if (section == null) { section = line.lowercase(); continue }
      if (line.equals("end", true)) { section = null; continue }
      val p = line.split(',', ' ', '\t').filter { it.isNotEmpty() }
      if (section == "txdp" && p.size >= 2) {
        spell(p[0]); spell(p[1]); children.getOrPut(p[1].lowercase()) { LinkedHashSet() } += p[0].lowercase()
      } else if (section in MODEL_SECTIONS && p.size >= 3) {
        spell(p[2]); txdsOf.getOrPut(p[1].lowercase()) { LinkedHashSet() } += p[2].lowercase()
        // Vehicles fall back to the common vehicle.txd.
        if (section == "cars") children.getOrPut("vehicle") { LinkedHashSet() } += p[2].lowercase()
      }
    }
  }

  private fun spell(txd: String) { spelling.getOrPut(txd.lowercase()) { LinkedHashSet() } += txd }

  /** [fileName]: "name.dff". Damaged models are skipped. */
  fun addModel(fileName: String, dff: ByteArray) {
    val model = fileName.lowercase().removeSuffix(".dff")
    // A model no .ide knows can use any TXD: it counts as a user that no pack covers.
    val txds: Set<String> = txdsOf[model] ?: setOf("?$model")
    for (t in runCatching { Rw.gameTextures(dff) }.getOrNull().orEmpty()) {
      users.getOrPut(t.lowercase()) { HashSet() } += txds
      texSpelling.getOrPut(t.lowercase()) { LinkedHashSet() } += t
    }
  }

  fun knows(fileName: String) = fileName.lowercase().removeSuffix(".dff") in txdsOf

  /** TXDs (lowercase) of the models that reference [tex]. */
  fun users(tex: String): Set<String> = users[tex.lowercase()].orEmpty()
  fun children(txd: String): Set<String> = children[txd.lowercase()].orEmpty()
  /** Every way the .ide files write [txd]; the game compares names case-sensitively. */
  fun spellings(txd: String): Set<String> = spelling[txd.lowercase()] ?: setOf(txd)
  /** Every way the models write [tex]. */
  fun texSpellings(tex: String): Set<String> = texSpelling[tex.lowercase()] ?: setOf(tex)

  companion object {
    private val MODEL_SECTIONS = setOf("objs", "tobj", "anim", "cars", "peds", "weap", "hier")

    /** .ide files the game can load: data/ and the SA-MP client's SAMP/. */
    fun ideFiles(gameDir: File): List<File> =
      listOf("data", "SAMP").flatMap { d -> File(gameDir, d).walkTopDown().filter { it.isFile && it.name.endsWith(".ide", true) } }

    /** Archives the game streams models from; stray copies ("gta3 - Copy.img") are not among them. */
    fun archives(gameDir: File): List<File> {
      val root = File(gameDir, "texdb")
      val names = TexDb.list(root).map { it.lowercase() } + "player"
      return root.listFiles().orEmpty().filter { it.name.endsWith(".img", true) && it.nameWithoutExtension.lowercase() in names }.sortedBy { it.name }
    }
  }
}
