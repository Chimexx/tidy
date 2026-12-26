package com.chimezie.tidy.core

import org.junit.Assert.*
import org.junit.Test

class RulesTest {
    private fun f(n: String) = FileItem("/s/Download/$n", 10, 0)

    @Test fun higherRuleWins() {
        val p = RuleEngine.plan(listOf(f("Receipt May.pdf"), f("Lease.pdf")), "downloads", RuleEngine.starter)
        assertEquals(listOf("Receipts", "PDFs"), p.matches.map { it.dest })
    }

    @Test fun anythingElseIsUnsorted() {
        val p = RuleEngine.plan(listOf(f("a.xyz"), f("b.docx"), f("c.apk")), "downloads", RuleEngine.starter)
        assertEquals(listOf("a.xyz", "b.docx"), p.unsorted.map { it.name })
        assertEquals("Apps", p.matches.single().dest)
    }

    @Test fun respectsSourceAndSwitch() {
        val r = Rule("x", "", "Work", kinds = setOf(Kind.PDF), source = "whatsapp")
        assertNull(RuleEngine.match(f("a.pdf"), "downloads", listOf(r)))
        assertNotNull(RuleEngine.match(f("a.pdf"), "whatsapp", listOf(r)))
        assertNull(RuleEngine.match(f("a.pdf"), "whatsapp", listOf(r.copy(enabled = false))))
    }

    @Test fun aRuleWithNoConditionsMatchesNothing() = assertNull(RuleEngine.match(f("a.pdf"), "downloads", listOf(Rule("x", "", "Work"))))

    @Test fun genreAndMemeRulesAskForFacts() {
        val facts = object : Facts {
            override fun genre(item: FileItem) = if ("Adaeze" in item.name) "Gospel" else null
            override fun isMeme(item: FileItem) = "lol" in item.name
        }
        val p = RuleEngine.plan(listOf(f("Adaeze - Joy.mp3"), f("who.mp3"), f("lol.jpg"), f("me.jpg")), "downloads", RuleEngine.starter, facts)
        assertEquals(mapOf("Adaeze - Joy.mp3" to "Gospel", "lol.jpg" to "Memes", "me.jpg" to "Images"), p.matches.associate { it.item.name to it.dest })
        assertEquals("who.mp3", p.unsorted.single().name)
    }

    @Test fun groupsBiggestFirst() {
        val p = RuleEngine.plan(listOf(f("a.pdf"), f("a.jpg"), f("b.jpg")), "downloads", RuleEngine.starter)
        assertEquals(listOf("Images", "PDFs"), p.groups.map { it.first })
    }

    @Test fun suggestsASharedWord() {
        assertEquals("invoice", RuleEngine.sharedWord(listOf("Invoice_0412.pdf", "invoice-0398.pdf")))
        assertNull(RuleEngine.sharedWord(listOf("IMG_001.jpg", "IMG_002.jpg")))
        assertNull(RuleEngine.sharedWord(listOf("Scan document.pdf", "Final document.pdf")))
        assertNull(RuleEngine.sharedWord(listOf("invoice.pdf")))
    }

    @Test fun starterRulesLeaveOtherFoldersAlone() {
        fun at(n: String, s: String) = RuleEngine.match(FileItem("/s/$n", 1, 0), s, RuleEngine.starter)?.dest
        assertNull("camera photos stay put", at("20261226_071200.jpg", "camera"))
        assertNull("so do ordinary screenshots", at("Screenshot_20261226_071200_Chrome.jpg", "screenshots"))
        assertEquals("Chats", at("Screenshot_20261226_071200_WhatsApp.jpg", "screenshots"))
        assertNull("WhatsApp is left alone", at("VID-20261226-WA0001.mp4", "whatsapp")); assertNull(at("IMG-20261226-WA0001.jpg", "whatsapp"))
    }

    @Test fun rulesSurviveBeingSaved() {
        assertEquals(RuleEngine.starter, RuleEngine.starter.map { RuleEngine.read(RuleEngine.write(it)) })
        assertNull(RuleEngine.read("nonsense"))
    }

    @Test fun matchesByExtension() {
        val r = Rule("x", "", "Work", exts = setOf("docx", "xyz"), source = "downloads")
        assertNotNull(RuleEngine.match(f("A.DOCX"), "downloads", listOf(r))); assertNotNull(RuleEngine.match(f("b.xyz"), "downloads", listOf(r)))
        assertNull(RuleEngine.match(f("docx.pdf"), "downloads", listOf(r))); assertEquals(r, RuleEngine.read(RuleEngine.write(r)))
    }

    @Test fun everythingOnlyFromOneFolder() {
        val r = Rule("x", "", "/Documents/Old", source = "x:Telegram")
        assertNotNull(RuleEngine.match(f("a.bin"), "x:Telegram", listOf(r))); assertNull(RuleEngine.match(f("a.bin"), "downloads", listOf(r)))
        assertNull("never the whole phone", RuleEngine.match(f("a.bin"), "downloads", listOf(r.copy(source = null))))
    }

    @Test fun rulesSavedByTheFirstVersionStillLoad() {
        val old = RuleEngine.write(Rule("x", "PDFs", "PDFs", setOf(Kind.PDF))).let { Line.of(*Line.parse(it).dropLast(1).toTypedArray()) }
        assertEquals(setOf(Kind.PDF), RuleEngine.read(old)!!.kinds)
    }
}
