package com.omnivault.explorer

import com.omnivault.explorer.core.database.OmniVaultDatabase
import com.omnivault.explorer.data.repositories.ExplorerOrganizationRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase3ExplorerOrgTest {

    @Test
    fun normalizeTagSanitizesAndValidates() {
        assertEquals("work", ExplorerOrganizationRepository.normalizeTag("  #Work!  "))
        assertEquals("tax-2026", ExplorerOrganizationRepository.normalizeTag("Tax 2026"))
        assertEquals("keep_me", ExplorerOrganizationRepository.normalizeTag("keep_me"))
        assertNull(ExplorerOrganizationRepository.normalizeTag("   "))
        assertNull(ExplorerOrganizationRepository.normalizeTag("###!!!"))
        assertNull(ExplorerOrganizationRepository.normalizeTag("a".repeat(40)))
    }

    @Test
    fun validateCollectionNameRejectsBlankAndSlashes() {
        assertEquals("Vacation Photos", ExplorerOrganizationRepository.validateCollectionName("  Vacation Photos "))
        assertNull(ExplorerOrganizationRepository.validateCollectionName(""))
        assertNull(ExplorerOrganizationRepository.validateCollectionName("   "))
        assertNull(ExplorerOrganizationRepository.validateCollectionName("foo/bar"))
        assertNull(ExplorerOrganizationRepository.validateCollectionName("foo\\bar"))
        assertNull(ExplorerOrganizationRepository.validateCollectionName("x".repeat(60)))
    }

    @Test
    fun vaultFilesAreStrictlyExcludedFromRecents() {
        assertTrue(ExplorerOrganizationRepository.isVaultPath("/storage/emulated/0/Download/secret.ovault", "secret.ovault"))
        assertTrue(ExplorerOrganizationRepository.isVaultPath("/storage/emulated/0/Download/OmniVault_Vault/doc.pdf", "doc.pdf"))
        assertFalse(ExplorerOrganizationRepository.isVaultPath("/storage/emulated/0/Movies/sample.mp4", "sample.mp4"))
    }

    @Test
    fun searchQueryNormalizationWorks() {
        assertEquals("invoice 2026", ExplorerOrganizationRepository.normalizeSearchQuery("  invoice 2026  "))
        assertNull(ExplorerOrganizationRepository.normalizeSearchQuery("   "))
        assertNull(ExplorerOrganizationRepository.normalizeSearchQuery("q".repeat(120)))
    }

    @Test
    fun migration1To2CreatesBothTablesWithExpectedKeys() {
        val cols = OmniVaultDatabase.SQL_CREATE_COLLECTIONS
        val items = OmniVaultDatabase.SQL_CREATE_COLLECTION_ITEMS
        assertTrue(cols.contains("CREATE TABLE IF NOT EXISTS `collections`"))
        assertTrue(cols.contains("`name` TEXT NOT NULL"))
        assertTrue(items.contains("CREATE TABLE IF NOT EXISTS `collection_items`"))
        assertTrue(items.contains("PRIMARY KEY(`collectionId`, `fileUri`)"))
    }
}
