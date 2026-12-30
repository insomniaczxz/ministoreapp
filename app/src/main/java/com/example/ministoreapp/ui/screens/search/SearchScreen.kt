package com.example.ministoreapp.ui.screens.search

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddShoppingCart
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ShoppingCartCheckout
import androidx.compose.material.icons.filled.Store
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ministoreapp.data.local.entities.ProductEntity
import com.example.ministoreapp.data.local.entities.ProductGroupEntity
import com.example.ministoreapp.data.local.entities.RestockItemEntity
import com.example.ministoreapp.ui.components.LinkBarcodeDialog
import com.example.ministoreapp.ui.components.QrScannerDialog
import com.example.ministoreapp.ui.components.clearTrailingIcon
import com.example.ministoreapp.util.BarcodeUtils
import kotlin.math.roundToInt

data class VariantGroupModel(
    val key: String,
    val title: String,
    val brand: String,
    val category: String,
    val storeName: String,
    val aliases: String,
    val isBeverage: Boolean,
    val hasWholesale: Boolean,
    val priceOptions: List<ProductEntity>
)

fun extractCleanVariantTitle(name: String): String {
    return name
        .replace(Regex("""\s*\(COLD\)""", RegexOption.IGNORE_CASE), "")
        .replace(Regex("""\s*\(\d+\s*[^)]+\)"""), "")
        .trim()
}

@OptIn(ExperimentalMaterial3Api::class)
@androidx.annotation.OptIn(androidx.camera.core.ExperimentalGetImage::class)
@Composable
fun SearchScreen(
    products: List<ProductEntity>,
    productGroups: List<ProductGroupEntity> = emptyList(),
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onAddToOrder: (RestockItemEntity) -> Unit,
    onAddToPosCart: (ProductEntity) -> Unit = {},
    onLinkBarcodeToProduct: (product: ProductEntity, barcode: String) -> Unit = { _, _ -> },
    onRequestAddNewProductWithBarcode: (barcode: String) -> Unit = {}
) {
    var activeCategoryFilter by remember { mutableStateOf("All") }
    var selectedVariantForRestock by remember { mutableStateOf<VariantGroupModel?>(null) }
    var showQrScanner by remember { mutableStateOf(false) }
    var scannedCodeNotFound by remember { mutableStateOf<String?>(null) }
    var scannedCodeMatches by remember { mutableStateOf<Pair<String, List<ProductEntity>>?>(null) }
    var barcodeToLink by remember { mutableStateOf<String?>(null) }
    val isTablet = LocalConfiguration.current.screenWidthDp >= 600

    // Group Products by Variant
    val variantGroups = remember(products) {
        val map = LinkedHashMap<String, MutableList<ProductEntity>>()
        for (prod in products) {
            val cleanTitle = extractCleanVariantTitle(prod.name)
            val groupKey = "${prod.groupId ?: "nogroup"}_$cleanTitle"
            map.getOrPut(groupKey) { mutableListOf() }.add(prod)
        }

        map.map { (key, groupProducts) ->
            val first = groupProducts.first()
            val cleanTitle = extractCleanVariantTitle(first.name)
            val hasWholesale = groupProducts.any { it.variantType == "WHOLESALE" || it.variantType == "COLD_WHOLESALE" }
            val isBeverage = groupProducts.any { it.isBeverage }

            VariantGroupModel(
                key = key,
                title = cleanTitle,
                brand = first.brand,
                category = first.category,
                storeName = first.storeName,
                aliases = first.aliases,
                isBeverage = isBeverage,
                hasWholesale = hasWholesale,
                priceOptions = groupProducts
            )
        }
    }

    val categories = remember(variantGroups) {
        val list = mutableListOf("All", "Wholesale", "Beverage")
        val uniqueCats = variantGroups.mapNotNull { it.category.ifBlank { null } }.distinct().sorted()
        list.addAll(uniqueCats.filter { !it.equals("Wholesale", ignoreCase = true) && !it.equals("Beverage", ignoreCase = true) })
        list
    }

    val filteredVariantGroups = remember(variantGroups, searchQuery, activeCategoryFilter) {
        variantGroups.filter { group ->
            val matchesSearch = searchQuery.isBlank() ||
                group.title.contains(searchQuery, ignoreCase = true) ||
                group.aliases.contains(searchQuery, ignoreCase = true) ||
                group.category.contains(searchQuery, ignoreCase = true) ||
                group.brand.contains(searchQuery, ignoreCase = true)

            val matchesCategory = when (activeCategoryFilter) {
                "All" -> true
                "Wholesale" -> group.hasWholesale
                "Beverage" -> group.isBeverage || group.category.equals("Beverage", ignoreCase = true)
                else -> group.category.equals(activeCategoryFilter, ignoreCase = true)
            }

            matchesSearch && matchesCategory
        }
    }

    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isDark) MaterialTheme.colorScheme.background else androidx.compose.ui.graphics.Color(0xFFF3F4F6))
            .padding(12.dp)
    ) {
        // Search Bar with QR Scanner Button on the right side
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                modifier = Modifier.weight(1f),
                placeholder = { Text("Search products, category, alias...", style = MaterialTheme.typography.bodyMedium) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search") },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchQueryChange("") }) {
                            Icon(Icons.Default.Clear, contentDescription = "Clear")
                        }
                    }
                },
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = if (isDark) MaterialTheme.colorScheme.surface else androidx.compose.ui.graphics.Color(0xFFFFFFFF),
                    unfocusedContainerColor = if (isDark) MaterialTheme.colorScheme.surface else androidx.compose.ui.graphics.Color(0xFFFFFFFF),
                    unfocusedBorderColor = if (isDark) MaterialTheme.colorScheme.outlineVariant else androidx.compose.ui.graphics.Color(0xFFE5E7EB)
                ),
                singleLine = true
            )

            FilledIconButton(
                onClick = { showQrScanner = true },
                modifier = Modifier.size(54.dp),
                shape = RoundedCornerShape(16.dp),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Icon(
                    imageVector = Icons.Default.QrCodeScanner,
                    contentDescription = "Scan QR or Barcode",
                    modifier = Modifier.size(26.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Filter Chips Row (Pure White inactive chips in Light Theme)
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(categories) { category ->
                FilterChip(
                    selected = activeCategoryFilter == category,
                    onClick = { activeCategoryFilter = category },
                    label = { Text(category, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold) },
                    shape = RoundedCornerShape(12.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else androidx.compose.ui.graphics.Color(0xFFFFFFFF)
                    )
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (filteredVariantGroups.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.FilterList,
                            contentDescription = null,
                            modifier = Modifier.size(26.dp),
                            tint = MaterialTheme.colorScheme.outline
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = if (searchQuery.isBlank()) "No products in inventory." else "No products matching '$searchQuery'",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        } else if (isTablet) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 320.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                gridItems(filteredVariantGroups, key = { it.key }) { variantGroup ->
                    VariantSearchCard(
                        group = variantGroup,
                        productGroups = productGroups,
                        onRestockClick = { selectedVariantForRestock = variantGroup }
                    )
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(filteredVariantGroups, key = { it.key }) { variantGroup ->
                    VariantSearchCard(
                        group = variantGroup,
                        productGroups = productGroups,
                        onRestockClick = { selectedVariantForRestock = variantGroup }
                    )
                }
            }
        }
    }

    // QR / Barcode Scanner Modal
    if (showQrScanner) {
        QrScannerDialog(
            title = "Scan Product QR / Barcode",
            subtitle = "Find, add to POS, or register a product",
            onDismiss = { showQrScanner = false },
            onCodeScanned = { code ->
                showQrScanner = false
                val matches = BarcodeUtils.findMatchingProducts(code, products, productGroups)
                if (matches.isNotEmpty()) {
                    scannedCodeMatches = code to matches
                } else {
                    scannedCodeNotFound = code
                }
            }
        )
    }

    // Scanned Code Matched Existing Product(s)
    scannedCodeMatches?.let { (code, matches) ->
        AlertDialog(
            onDismissRequest = { scannedCodeMatches = null },
            shape = RoundedCornerShape(24.dp),
            icon = {
                Icon(
                    imageVector = Icons.Default.QrCodeScanner,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = { Text("Product Found", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Code: $code",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    matches.forEach { prod ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(prod.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                                    Text(
                                        "₱${prod.sellingPrice.roundToInt()}${if (prod.unit.isNotBlank()) " / ${prod.unit}" else ""}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Button(
                                    onClick = {
                                        onAddToPosCart(prod)
                                        scannedCodeMatches = null
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Icon(Icons.Default.AddShoppingCart, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("POS", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onSearchQueryChange(matches.first().name)
                    scannedCodeMatches = null
                }) {
                    Text("Filter in Search")
                }
            },
            dismissButton = {
                TextButton(onClick = { scannedCodeMatches = null }) { Text("Close") }
            }
        )
    }

    // Scanned Code Not Found -> Add as New or Link to Existing
    scannedCodeNotFound?.let { code ->
        AlertDialog(
            onDismissRequest = { scannedCodeNotFound = null },
            shape = RoundedCornerShape(24.dp),
            icon = {
                Icon(
                    imageVector = Icons.Default.QrCodeScanner,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = { Text("Code Not Registered", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "No product is linked to:\n$code",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Button(
                        onClick = {
                            scannedCodeNotFound = null
                            onRequestAddNewProductWithBarcode(code)
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Add as New Product", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = {
                            scannedCodeNotFound = null
                            barcodeToLink = code
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Add to Existing Product", fontWeight = FontWeight.Bold)
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { scannedCodeNotFound = null }) { Text("Cancel") }
            }
        )
    }

    // Link Barcode Dialog
    barcodeToLink?.let { code ->
        LinkBarcodeDialog(
            scannedCode = code,
            products = products,
            onDismiss = { barcodeToLink = null },
            onSelectProduct = { prod ->
                onLinkBarcodeToProduct(prod, code)
                barcodeToLink = null
            }
        )
    }

    // Restock Selection Dialog (Excludes Cold Items)
    selectedVariantForRestock?.let { variantGroup ->
        val nonColdOptions = remember(variantGroup) {
            variantGroup.priceOptions.filter {
                it.variantType != "COLD_RETAIL" &&
                    it.variantType != "COLD_WHOLESALE" &&
                    !it.name.contains("(COLD)", ignoreCase = true)
            }
        }

        RestockSelectionModal(
            variantTitle = variantGroup.title,
            options = if (nonColdOptions.isNotEmpty()) nonColdOptions else variantGroup.priceOptions,
            onDismiss = { selectedVariantForRestock = null },
            onConfirmRestock = { selectedProduct, qty ->
                val restockItem = RestockItemEntity(
                    name = selectedProduct.name,
                    cost = selectedProduct.cost,
                    sellingPrice = selectedProduct.sellingPrice,
                    quantity = qty,
                    unit = selectedProduct.unit,
                    unitSize = selectedProduct.unitSize
                )
                onAddToOrder(restockItem)
                selectedVariantForRestock = null
            }
        )
    }
}

@Composable
fun VariantSearchCard(
    group: VariantGroupModel,
    productGroups: List<ProductGroupEntity> = emptyList(),
    onRestockClick: () -> Unit
) {
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val firstOpt = group.priceOptions.firstOrNull()
    val parentGroup = remember(firstOpt, productGroups) {
        productGroups.find { it.id == firstOpt?.groupId }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isDark) MaterialTheme.colorScheme.surfaceContainerLow else androidx.compose.ui.graphics.Color(0xFFFFFFFF)
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isDark) 0.dp else 2.dp),
        border = BorderStroke(1.dp, if (isDark) MaterialTheme.colorScheme.outlineVariant else androidx.compose.ui.graphics.Color(0xFFE5E7EB))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            // Header Row: Title & Restock Button (Vendor Info Removed)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = group.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                Spacer(modifier = Modifier.width(8.dp))

                FilledTonalButton(
                    onClick = onRestockClick,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    ),
                    modifier = Modifier.height(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Restock",
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(2.dp))
                    Text("Restock", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Price Badges Row (Separated Retail & Bundle Tags, Doubled Size)
            val badges = remember(group.priceOptions, parentGroup) {
                val list = mutableListOf<Triple<String, String, String>>() // icon, label, variantType key
                val sorted = group.priceOptions.sortedBy { option ->
                    when (option.variantType) {
                        "COLD_RETAIL" -> 1
                        "RETAIL" -> 2
                        "COLD_WHOLESALE" -> 3
                        "WHOLESALE" -> 4
                        else -> 5
                    }
                }
                for (option in sorted) {
                    when (option.variantType) {
                        "WHOLESALE" -> list.add(Triple("📦", "₱${option.sellingPrice.roundToInt()} (${option.unit.ifBlank { "Case" }})", "WHOLESALE"))
                        "COLD_WHOLESALE" -> list.add(Triple("🧊", "₱${option.sellingPrice.roundToInt()} (Cold Case)", "COLD_WHOLESALE"))
                        "COLD_RETAIL" -> list.add(Triple("❄️", "₱${option.sellingPrice.roundToInt()} (Cold)", "COLD_RETAIL"))
                        else -> {
                            if (parentGroup != null && parentGroup.bundlePrice > 0) {
                                list.add(Triple("📦", "${parentGroup.bundleQty} for ₱${parentGroup.bundlePrice.roundToInt()} (Bundle)", "BUNDLE"))
                                list.add(Triple("🏷️", "₱${option.sellingPrice.roundToInt()} / pc", "RETAIL"))
                            } else {
                                list.add(Triple("🏷️", "₱${option.sellingPrice.roundToInt()}", "RETAIL"))
                            }
                        }
                    }
                }
                list
            }

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                items(badges) { (badgeIcon, badgeLabel, badgeType) ->
                    val (bgFill, borderCol, textCol) = when (badgeType) {
                        "COLD_RETAIL" -> if (isDark) {
                            Triple(Color(0xFF38BDF8).copy(alpha = 0.15f), Color(0xFF38BDF8).copy(alpha = 0.75f), Color(0xFF7DD3FC))
                        } else {
                            Triple(Color(0xFF0284C7).copy(alpha = 0.12f), Color(0xFF0284C7).copy(alpha = 0.65f), Color(0xFF0369A1))
                        }
                        "COLD_WHOLESALE" -> if (isDark) {
                            Triple(Color(0xFF818CF8).copy(alpha = 0.16f), Color(0xFF818CF8).copy(alpha = 0.80f), Color(0xFFA5B4FC))
                        } else {
                            Triple(Color(0xFF6366F1).copy(alpha = 0.12f), Color(0xFF6366F1).copy(alpha = 0.65f), Color(0xFF4338CA))
                        }
                        "BUNDLE" -> if (isDark) {
                            Triple(Color(0xFF4ADE80).copy(alpha = 0.15f), Color(0xFF4ADE80).copy(alpha = 0.75f), Color(0xFF86EFAC))
                        } else {
                            Triple(Color(0xFF22C55E).copy(alpha = 0.14f), Color(0xFF16A34A).copy(alpha = 0.65f), Color(0xFF15803D))
                        }
                        "WHOLESALE" -> if (isDark) {
                            Triple(Color(0xFFFACC15).copy(alpha = 0.15f), Color(0xFFFACC15).copy(alpha = 0.75f), Color(0xFFFDE047))
                        } else {
                            Triple(Color(0xFFEAB308).copy(alpha = 0.16f), Color(0xFFD97706).copy(alpha = 0.65f), Color(0xFFB45309))
                        }
                        else -> if (isDark) { // RETAIL
                            Triple(Color(0xFFFFFFFF).copy(alpha = 0.06f), Color(0xFF49454F), Color(0xFFF3F4F6))
                        } else {
                            Triple(Color(0xFF000000).copy(alpha = 0.05f), Color(0xFFCAC4D0), Color(0xFF111827))
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = bgFill,
                        border = BorderStroke(1.dp, borderCol)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(badgeIcon, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = badgeLabel,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = textCol
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun RestockSelectionModal(
    variantTitle: String,
    options: List<ProductEntity>,
    onDismiss: () -> Unit,
    onConfirmRestock: (ProductEntity, Int) -> Unit
) {
    var selectedProduct by remember(options) { mutableStateOf(options.firstOrNull()) }
    var quantityInput by remember { mutableStateOf("1") }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.ShoppingCartCheckout,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        },
        title = { Text("Add to Restock List", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = variantTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                if (options.size > 1) {
                    Text("Select Packaging / Unit:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        options.forEach { option ->
                            val unitLabel = if (option.isWholesaleParent || option.variantType == "WHOLESALE") {
                                "${option.unit.ifBlank { "Case" }} (₱${option.sellingPrice.roundToInt()})"
                            } else {
                                "${option.unit.ifBlank { "Piece" }} (₱${option.sellingPrice.roundToInt()})"
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (selectedProduct?.id == option.id) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                                        else MaterialTheme.colorScheme.surfaceContainerLow
                                    )
                                    .clickable { selectedProduct = option }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = selectedProduct?.id == option.id,
                                    onClick = { selectedProduct = option }
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Column {
                                    Text(
                                        text = option.name,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Cost: ₱${option.cost.roundToInt()} · Price: ₱${option.sellingPrice.roundToInt()}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                } else selectedProduct?.let { prod ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = "Price: ₱${prod.sellingPrice.roundToInt()}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Cost: ₱${prod.cost.roundToInt()}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                }

                OutlinedTextField(
                    value = quantityInput,
                    onValueChange = { if (it.all { char -> char.isDigit() }) quantityInput = it },
                    label = { Text("Quantity") },
                    trailingIcon = clearTrailingIcon(quantityInput) { quantityInput = "" },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    selectedProduct?.let { prod ->
                        val qty = quantityInput.toIntOrNull() ?: 1
                        onConfirmRestock(prod, qty)
                    }
                },
                enabled = selectedProduct != null,
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Save", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
        shape = RoundedCornerShape(24.dp)
    )
}
