package com.example.ministoreapp.util

import com.example.ministoreapp.data.local.entities.ProductEntity
import com.example.ministoreapp.data.local.entities.ProductGroupEntity

/**
 * Shared helpers for storing, normalizing, and matching barcodes / QR codes.
 * Products and product groups can hold one or more comma-separated codes.
 */
object BarcodeUtils {

    fun normalizeCode(raw: String): String = raw.trim()

    fun parseCodes(raw: String): List<String> {
        if (raw.isBlank()) return emptyList()
        return raw.split(",", ";", "\n")
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
    }

    fun appendCode(existing: String, newCode: String): String {
        val clean = normalizeCode(newCode)
        if (clean.isBlank()) return existing
        val codes = parseCodes(existing).toMutableList()
        if (codes.none { it.equals(clean, ignoreCase = true) }) {
            codes.add(clean)
        }
        return codes.joinToString(", ")
    }

    fun matchesCode(storedCodes: String, targetCode: String): Boolean {
        val cleanTarget = normalizeCode(targetCode)
        if (cleanTarget.isBlank() || storedCodes.isBlank()) return false
        return parseCodes(storedCodes).any { it.equals(cleanTarget, ignoreCase = true) }
    }

    /**
     * Finds all products matching a scanned barcode/QR code.
     * Checks product-level barcodes first, then falls back to group-level barcodes.
     */
    fun findMatchingProducts(
        code: String,
        products: List<ProductEntity>,
        groups: List<ProductGroupEntity> = emptyList()
    ): List<ProductEntity> {
        val clean = normalizeCode(code)
        if (clean.isBlank()) return emptyList()

        val directMatches = products.filter { matchesCode(it.barcode, clean) }
        if (directMatches.isNotEmpty()) return directMatches

        val matchingGroupIds = groups
            .filter { matchesCode(it.barcode, clean) }
            .map { it.id }
            .toSet()

        if (matchingGroupIds.isNotEmpty()) {
            return products.filter { it.groupId != null && it.groupId in matchingGroupIds }
        }

        return emptyList()
    }

    fun findMatchingGroup(
        code: String,
        groups: List<ProductGroupEntity>
    ): ProductGroupEntity? {
        val clean = normalizeCode(code)
        if (clean.isBlank()) return null
        return groups.firstOrNull { matchesCode(it.barcode, clean) }
    }
}
