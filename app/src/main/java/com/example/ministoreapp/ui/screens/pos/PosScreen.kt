package com.example.ministoreapp.ui.screens.pos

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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ShoppingCart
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
import com.example.ministoreapp.data.local.entities.HeldCartEntity
import com.example.ministoreapp.data.local.entities.ProductEntity
import com.example.ministoreapp.data.local.entities.ProductGroupEntity
import com.example.ministoreapp.ui.components.LinkBarcodeDialog
import com.example.ministoreapp.ui.components.QrScannerDialog
import com.example.ministoreapp.util.BarcodeUtils
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt

data class PosCartItem(
    val id: String = UUID.randomUUID().toString(),
    val productId: String? = null,
    val name: String,
    val unitPrice: Double,
    val quantity: Int = 1,
    val unit: String = "",
    val barcode: String = "",
    val isManual: Boolean = false
) {
    val lineTotal: Double get() = unitPrice * quantity
}

private val posGson = Gson()

fun serializeCartItems(items: List<PosCartItem>): String = posGson.toJson(items)

fun deserializeCartItems(json: String): List<PosCartItem> {
    return try {
        val type = object : TypeToken<List<PosCartItem>>() {}.type
        posGson.fromJson<List<PosCartItem>>(json, type) ?: emptyList()
    } catch (_: Exception) {
        emptyList()
    }
}

private fun formatPeso(amount: Double): String {
    return if (amount % 1.0 == 0.0) {
        "₱${amount.roundToInt()}"
    } else {
        "₱${String.format(Locale.US, "%.2f", amount)}"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@androidx.annotation.OptIn(androidx.camera.core.ExperimentalGetImage::class)
@Composable
fun PosScreen(
    products: List<ProductEntity>,
    productGroups: List<ProductGroupEntity>,
    heldCarts: List<HeldCartEntity>,
    cartItems: List<PosCartItem>,
    onCartItemsChange: (List<PosCartItem>) -> Unit,
    onHoldCart: (label: String, items: List<PosCartItem>) -> Unit,
    onResumeHeldCart: (HeldCartEntity) -> Unit,
    onDeleteHeldCart: (HeldCartEntity) -> Unit,
    onCompleteSale: (items: List<PosCartItem>, total: Double, tendered: Double, change: Double) -> Unit,
    onLinkBarcodeToProduct: (product: ProductEntity, barcode: String) -> Unit,
    onRequestAddNewProductWithBarcode: (barcode: String) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf("All") }

    var showScanner by remember { mutableStateOf(false) }
    var showManualAddDialog by remember { mutableStateOf(false) }
    var manualAddPrefillBarcode by remember { mutableStateOf("") }

    var unknownScannedCode by remember { mutableStateOf<String?>(null) }
    var barcodeToLink by remember { mutableStateOf<String?>(null) }
    var scannedMultipleMatches by remember { mutableStateOf<List<ProductEntity>?>(null) }

    var showHoldDialog by remember { mutableStateOf(false) }
    var showHeldCartsSheet by remember { mutableStateOf(false) }
    var pendingResumeCart by remember { mutableStateOf<HeldCartEntity?>(null) }

    var showCheckoutDialog by remember { mutableStateOf(false) }
    var lastReceiptSummary by remember { mutableStateOf<String?>(null) }

    // Phone-only toggle between Catalog and Cart
    var showPhoneCartSheet by remember { mutableStateOf(false) }

    val cartTotal = remember(cartItems) { cartItems.sumOf { it.lineTotal } }
    val cartCount = remember(cartItems) { cartItems.sumOf { it.quantity } }

    fun addProductToCart(product: ProductEntity) {
        val existingIdx = cartItems.indexOfFirst { !it.isManual && it.productId == product.id }
        val updated = if (existingIdx >= 0) {
            cartItems.toMutableList().apply {
                val curr = this[existingIdx]
                this[existingIdx] = curr.copy(quantity = curr.quantity + 1)
            }
        } else {
            cartItems + PosCartItem(
                productId = product.id,
                name = product.name,
                unitPrice = product.sellingPrice,
                quantity = 1,
                unit = product.unit,
                barcode = product.barcode,
                isManual = false
            )
        }
        onCartItemsChange(updated)
    }

    fun addManualItemToCart(name: String, price: Double, qty: Int, unit: String, barcode: String) {
        val updated = cartItems + PosCartItem(
            productId = null,
            name = name.trim(),
            unitPrice = price,
            quantity = qty.coerceAtLeast(1),
            unit = unit.trim(),
            barcode = barcode.trim(),
            isManual = true
        )
        onCartItemsChange(updated)
    }

    fun updateItemQty(itemId: String, newQty: Int) {
        val updated = if (newQty <= 0) {
            cartItems.filterNot { it.id == itemId }
        } else {
            cartItems.map { if (it.id == itemId) it.copy(quantity = newQty) else it }
        }
        onCartItemsChange(updated)
    }

    val categories = remember(products) {
        val cats = products.mapNotNull { it.category.ifBlank { null } }.distinct().sorted()
        listOf("All", "Retail", "Wholesale") + cats.filterNot {
            it.equals("Retail", ignoreCase = true) || it.equals("Wholesale", ignoreCase = true)
        }
    }

    val filteredProducts = remember(products, searchQuery, activeFilter) {
        val q = searchQuery.trim()
        products.filter { prod ->
            val matchesSearch = q.isBlank() ||
                prod.name.contains(q, ignoreCase = true) ||
                prod.aliases.contains(q, ignoreCase = true) ||
                prod.brand.contains(q, ignoreCase = true) ||
                prod.category.contains(q, ignoreCase = true) ||
                prod.barcode.contains(q, ignoreCase = true)

            val matchesFilter = when (activeFilter) {
                "All" -> true
                "Wholesale" -> prod.isWholesaleParent ||
                    prod.variantType == "WHOLESALE" ||
                    prod.variantType == "COLD_WHOLESALE"
                "Retail" -> !prod.isWholesaleParent &&
                    prod.variantType != "WHOLESALE" &&
                    prod.variantType != "COLD_WHOLESALE"
                else -> prod.category.equals(activeFilter, ignoreCase = true)
            }
            matchesSearch && matchesFilter
        }
    }

    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val bgColor = if (isDark) MaterialTheme.colorScheme.background else Color(0xFFF3F4F6)
    val isTablet = LocalConfiguration.current.screenWidthDp >= 600

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
    ) {

        val catalogPane: @Composable (Modifier) -> Unit = { modifier ->
            Column(
                modifier = modifier
                    .fillMaxHeight()
                    .padding(12.dp)
            ) {
                // Top Search Row + QR Button + Manual Add + Held Carts
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        modifier = Modifier.weight(1f),
                        placeholder = {
                            Text(
                                "Search product or barcode...",
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search") },
                        trailingIcon = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Default.Clear, contentDescription = "Clear")
                                    }
                                }
                                IconButton(onClick = { showScanner = true }) {
                                    Icon(
                                        imageVector = Icons.Default.QrCodeScanner,
                                        contentDescription = "Scan QR or Barcode",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        },
                        shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = if (isDark) MaterialTheme.colorScheme.surface else Color.White,
                            unfocusedContainerColor = if (isDark) MaterialTheme.colorScheme.surface else Color.White,
                            unfocusedBorderColor = if (isDark) MaterialTheme.colorScheme.outlineVariant else Color(0xFFE5E7EB)
                        ),
                        singleLine = true
                    )

                    FilledTonalIconButton(
                        onClick = {
                            manualAddPrefillBarcode = ""
                            showManualAddDialog = true
                        },
                        modifier = Modifier.size(50.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Manual Add Product"
                        )
                    }

                    // Held / Saved Carts Button with Badge
                    BadgedBox(
                        badge = {
                            if (heldCarts.isNotEmpty()) {
                                Badge { Text(heldCarts.size.toString()) }
                            }
                        }
                    ) {
                        FilledTonalIconButton(
                            onClick = { showHeldCartsSheet = true },
                            modifier = Modifier.size(50.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = if (heldCarts.isNotEmpty())
                                    MaterialTheme.colorScheme.tertiaryContainer
                                else
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Default.PauseCircle,
                                contentDescription = "Saved / Held Carts"
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Filter Chips
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(categories) { cat ->
                        FilterChip(
                            selected = activeFilter == cat,
                            onClick = { activeFilter = cat },
                            label = {
                                Text(
                                    cat,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else Color.White
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Product Grid (Adaptive columns on Tablet & Phone)
                if (filteredProducts.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.PointOfSale,
                                contentDescription = null,
                                modifier = Modifier.size(40.dp),
                                tint = MaterialTheme.colorScheme.outline
                            )
                            Text(
                                text = if (searchQuery.isBlank()) "No products yet" else "No match for \"$searchQuery\"",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            FilledTonalButton(
                                onClick = {
                                    manualAddPrefillBarcode = ""
                                    showManualAddDialog = true
                                },
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Add Manual Item")
                            }
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = if (isTablet) 170.dp else 155.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = if (isTablet) 12.dp else 88.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        gridItems(filteredProducts, key = { it.id }) { product ->
                            val qtyInCart = cartItems
                                .firstOrNull { !it.isManual && it.productId == product.id }
                                ?.quantity ?: 0
                            PosProductTile(
                                product = product,
                                qtyInCart = qtyInCart,
                                onClick = { addProductToCart(product) }
                            )
                        }
                    }
                }
            }
        }

        val cartPane: @Composable (Modifier) -> Unit = { modifier ->
            PosCartPanel(
                modifier = modifier,
                cartItems = cartItems,
                cartTotal = cartTotal,
                cartCount = cartCount,
                heldCartCount = heldCarts.size,
                onUpdateQty = { id, qty -> updateItemQty(id, qty) },
                onClearCart = { onCartItemsChange(emptyList()) },
                onHoldCartClick = { showHoldDialog = true },
                onOpenHeldCarts = { showHeldCartsSheet = true },
                onManualAddClick = {
                    manualAddPrefillBarcode = ""
                    showManualAddDialog = true
                },
                onCheckoutClick = { showCheckoutDialog = true }
            )
        }

        if (isTablet) {
            // Tablet: Side-by-side two-pane POS layout
            Row(modifier = Modifier.fillMaxSize()) {
                catalogPane(Modifier.weight(1.45f))
                VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                cartPane(
                    Modifier
                        .weight(1f)
                        .widthIn(min = 320.dp, max = 460.dp)
                        .fillMaxHeight()
                )
            }
        } else {
            // Phone: Full-screen catalog + sticky floating Cart Summary bar
            Box(modifier = Modifier.fillMaxSize()) {
                catalogPane(Modifier.fillMaxSize())

                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(12.dp)
                        .clickable { showPhoneCartSheet = true },
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.primary,
                    shadowElevation = 6.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ShoppingCart,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary
                            )
                            Column {
                                Text(
                                    text = if (cartCount == 0) "Cart is empty" else "$cartCount item${if (cartCount == 1) "" else "s"} in cart",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                if (heldCarts.isNotEmpty()) {
                                    Text(
                                        text = "${heldCarts.size} saved for later",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
                                    )
                                }
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = formatPeso(cartTotal),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            if (cartItems.isNotEmpty()) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.2f)
                                ) {
                                    Text(
                                        text = "View",
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Phone Cart Modal Bottom Sheet
    if (showPhoneCartSheet) {
        ModalBottomSheet(
            onDismissRequest = { showPhoneCartSheet = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            PosCartPanel(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 320.dp, max = 580.dp),
                cartItems = cartItems,
                cartTotal = cartTotal,
                cartCount = cartCount,
                heldCartCount = heldCarts.size,
                onUpdateQty = { id, qty -> updateItemQty(id, qty) },
                onClearCart = { onCartItemsChange(emptyList()) },
                onHoldCartClick = {
                    showPhoneCartSheet = false
                    showHoldDialog = true
                },
                onOpenHeldCarts = {
                    showPhoneCartSheet = false
                    showHeldCartsSheet = true
                },
                onManualAddClick = {
                    manualAddPrefillBarcode = ""
                    showManualAddDialog = true
                },
                onCheckoutClick = {
                    showPhoneCartSheet = false
                    showCheckoutDialog = true
                }
            )
        }
    }

    // QR / Barcode Scanner
    if (showScanner) {
        QrScannerDialog(
            title = "Scan Product for POS",
            subtitle = "Scan QR or barcode to add to cart",
            onDismiss = { showScanner = false },
            onCodeScanned = { code ->
                showScanner = false
                val matches = BarcodeUtils.findMatchingProducts(code, products, productGroups)
                when {
                    matches.size == 1 -> addProductToCart(matches.first())
                    matches.size > 1 -> scannedMultipleMatches = matches
                    else -> unknownScannedCode = code
                }
            }
        )
    }

    // Multiple Variant Match Picker
    scannedMultipleMatches?.let { matches ->
        AlertDialog(
            onDismissRequest = { scannedMultipleMatches = null },
            shape = RoundedCornerShape(24.dp),
            title = { Text("Select Product Variant", fontWeight = FontWeight.Bold) },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(matches, key = { it.id }) { prod ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    addProductToCart(prod)
                                    scannedMultipleMatches = null
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = prod.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = formatPeso(prod.sellingPrice),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { scannedMultipleMatches = null }) { Text("Cancel") }
            }
        )
    }

    // Scanned Code Not Found Dialog
    unknownScannedCode?.let { code ->
        AlertDialog(
            onDismissRequest = { unknownScannedCode = null },
            shape = RoundedCornerShape(24.dp),
            icon = {
                Icon(
                    imageVector = Icons.Default.QrCodeScanner,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = { Text("Product Not Found", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "No product is linked to code:\n$code",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Button(
                        onClick = {
                            unknownScannedCode = null
                            manualAddPrefillBarcode = code
                            showManualAddDialog = true
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.AddShoppingCart, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Manual Add to Cart", fontWeight = FontWeight.Bold)
                    }
                    FilledTonalButton(
                        onClick = {
                            unknownScannedCode = null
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
                            unknownScannedCode = null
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
                TextButton(onClick = { unknownScannedCode = null }) { Text("Cancel") }
            }
        )
    }

    // Link Scanned Barcode to Existing Product
    barcodeToLink?.let { code ->
        LinkBarcodeDialog(
            scannedCode = code,
            products = products,
            onDismiss = { barcodeToLink = null },
            onSelectProduct = { prod ->
                onLinkBarcodeToProduct(prod, code)
                addProductToCart(prod.copy(barcode = BarcodeUtils.appendCode(prod.barcode, code)))
                barcodeToLink = null
            }
        )
    }

    // Manual Product Addition Dialog
    if (showManualAddDialog) {
        ManualPosItemDialog(
            prefillBarcode = manualAddPrefillBarcode,
            onDismiss = { showManualAddDialog = false },
            onAddToCart = { name, price, qty, unit, barcode ->
                addManualItemToCart(name, price, qty, unit, barcode)
                showManualAddDialog = false
            }
        )
    }

    // Save for Later / Hold Cart Dialog
    if (showHoldDialog) {
        var labelInput by remember { mutableStateOf("Customer #${heldCarts.size + 1}") }
        AlertDialog(
            onDismissRequest = { showHoldDialog = false },
            shape = RoundedCornerShape(24.dp),
            icon = { Icon(Icons.Default.PauseCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text("Save Cart for Later", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Pause this customer's cart (${cartCount} item${if (cartCount == 1) "" else "s"}, ${formatPeso(cartTotal)}) so you can serve the next customer.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = labelInput,
                        onValueChange = { labelInput = it },
                        label = { Text("Customer Label / Note") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val finalLabel = labelInput.trim().ifBlank { "Customer #${heldCarts.size + 1}" }
                        onHoldCart(finalLabel, cartItems)
                        onCartItemsChange(emptyList())
                        showHoldDialog = false
                    },
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Save for Later", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showHoldDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Held / Saved Carts Sheet
    if (showHeldCartsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showHeldCartsSheet = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Saved Carts (${heldCarts.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                if (heldCarts.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No saved carts right now.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    val timeFmt = remember { SimpleDateFormat("h:mm a", Locale.getDefault()) }
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.heightIn(max = 380.dp)
                    ) {
                        items(heldCarts, key = { it.id }) { held ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = held.label,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "${held.itemCount} items · ${formatPeso(held.totalAmount)} · ${timeFmt.format(Date(held.createdAt))}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        IconButton(onClick = { onDeleteHeldCart(held) }) {
                                            Icon(
                                                imageVector = Icons.Default.DeleteOutline,
                                                contentDescription = "Delete saved cart",
                                                tint = MaterialTheme.colorScheme.error
                                            )
                                        }
                                        Button(
                                            onClick = {
                                                showHeldCartsSheet = false
                                                if (cartItems.isNotEmpty()) {
                                                    pendingResumeCart = held
                                                } else {
                                                    onResumeHeldCart(held)
                                                }
                                            },
                                            shape = RoundedCornerShape(10.dp),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                        ) {
                                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Resume", fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Resume Conflict Confirmation (if current cart already has items)
    pendingResumeCart?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingResumeCart = null },
            shape = RoundedCornerShape(24.dp),
            title = { Text("Current Cart Not Empty", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Save the current customer's cart (${formatPeso(cartTotal)}) for later before resuming \"${target.label}\"?",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onHoldCart("Customer #${heldCarts.size + 1}", cartItems)
                        onResumeHeldCart(target)
                        pendingResumeCart = null
                    },
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Save Current & Resume", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = {
                            onResumeHeldCart(target)
                            pendingResumeCart = null
                        }
                    ) {
                        Text("Replace", color = MaterialTheme.colorScheme.error)
                    }
                    TextButton(onClick = { pendingResumeCart = null }) {
                        Text("Cancel")
                    }
                }
            }
        )
    }

    // Checkout Dialog
    if (showCheckoutDialog) {
        PosCheckoutDialog(
            total = cartTotal,
            itemCount = cartCount,
            onDismiss = { showCheckoutDialog = false },
            onConfirmSale = { tendered, change ->
                val summary = "Sale Complete · $cartCount items\nTotal: ${formatPeso(cartTotal)}\nCash: ${formatPeso(tendered)}\nChange: ${formatPeso(change)}"
                onCompleteSale(cartItems, cartTotal, tendered, change)
                onCartItemsChange(emptyList())
                showCheckoutDialog = false
                lastReceiptSummary = summary
            }
        )
    }

    // Receipt Confirmation Dialog
    lastReceiptSummary?.let { summary ->
        AlertDialog(
            onDismissRequest = { lastReceiptSummary = null },
            shape = RoundedCornerShape(24.dp),
            icon = {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = Color(0xFF0B5E38),
                    modifier = Modifier.size(40.dp)
                )
            },
            title = { Text("Payment Successful", fontWeight = FontWeight.Bold) },
            text = { Text(summary, style = MaterialTheme.typography.bodyMedium) },
            confirmButton = {
                Button(
                    onClick = { lastReceiptSummary = null },
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("New Sale", fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

@Composable
private fun PosProductTile(
    product: ProductEntity,
    qtyInCart: Int,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (qtyInCart > 0) 2.dp else 1.dp,
            color = if (qtyInCart > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 104.dp)
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Text(
                    text = product.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (qtyInCart > 0) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = qtyInCart.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Text(
                    text = product.unit.ifBlank { product.variantType ?: "pc" },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = formatPeso(product.sellingPrice),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun PosCartPanel(
    modifier: Modifier = Modifier,
    cartItems: List<PosCartItem>,
    cartTotal: Double,
    cartCount: Int,
    heldCartCount: Int,
    onUpdateQty: (String, Int) -> Unit,
    onClearCart: () -> Unit,
    onHoldCartClick: () -> Unit,
    onOpenHeldCarts: () -> Unit,
    onManualAddClick: () -> Unit,
    onCheckoutClick: () -> Unit
) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Cart Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Current Cart ($cartCount)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    if (heldCartCount > 0) {
                        Text(
                            text = "$heldCartCount saved cart${if (heldCartCount == 1) "" else "s"} — tap to resume",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable(onClick = onOpenHeldCarts)
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(onClick = onManualAddClick) {
                        Icon(
                            imageVector = Icons.Default.AddShoppingCart,
                            contentDescription = "Add manual item",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    if (cartItems.isNotEmpty()) {
                        IconButton(onClick = onClearCart) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Clear cart",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Cart Items List
            if (cartItems.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ShoppingCart,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.size(38.dp)
                        )
                        Text(
                            text = "Tap products or scan QR to add",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (heldCartCount > 0) {
                            OutlinedButton(
                                onClick = onOpenHeldCarts,
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Resume Saved Cart ($heldCartCount)")
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(cartItems, key = { it.id }) { item ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val sub = buildString {
                                        append(formatPeso(item.unitPrice))
                                        if (item.unit.isNotBlank()) append(" / ${item.unit}")
                                        if (item.isManual) append(" · Manual")
                                    }
                                    Text(
                                        text = sub,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = { onUpdateQty(item.id, item.quantity - 1) },
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(Icons.Default.Remove, contentDescription = "Decrease", modifier = Modifier.size(16.dp))
                                    }
                                    Text(
                                        text = item.quantity.toString(),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 4.dp)
                                    )
                                    IconButton(
                                        onClick = { onUpdateQty(item.id, item.quantity + 1) },
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(Icons.Default.Add, contentDescription = "Increase", modifier = Modifier.size(16.dp))
                                    }
                                }

                                Text(
                                    text = formatPeso(item.lineTotal),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Total & Actions Footer
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Total",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = formatPeso(cartTotal),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onHoldCartClick,
                        enabled = cartItems.isNotEmpty(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Icon(Icons.Default.PauseCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Save", fontWeight = FontWeight.Bold)
                    }

                    Button(
                        onClick = onCheckoutClick,
                        enabled = cartItems.isNotEmpty(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1.4f)
                            .height(48.dp)
                    ) {
                        Text("Checkout", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun ManualPosItemDialog(
    prefillBarcode: String,
    onDismiss: () -> Unit,
    onAddToCart: (name: String, price: Double, qty: Int, unit: String, barcode: String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var priceInput by remember { mutableStateOf("") }
    var qtyInput by remember { mutableStateOf("1") }
    var unit by remember { mutableStateOf("") }
    var barcode by remember { mutableStateOf(prefillBarcode) }

    val parsedPrice = priceInput.toDoubleOrNull() ?: 0.0
    val parsedQty = qtyInput.toIntOrNull() ?: 1
    val canSave = name.isNotBlank() && parsedPrice > 0.0 && parsedQty > 0

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        icon = { Icon(Icons.Default.AddShoppingCart, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text("Add Manual Product", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Product Name *") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = priceInput,
                        onValueChange = { input ->
                            if (input.matches(Regex("""^\d*\.?\d*$"""))) priceInput = input
                        },
                        label = { Text("Price (₱) *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = qtyInput,
                        onValueChange = { if (it.all { c -> c.isDigit() }) qtyInput = it },
                        label = { Text("Qty") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.width(84.dp)
                    )
                }
                OutlinedTextField(
                    value = unit,
                    onValueChange = { unit = it },
                    label = { Text("Unit (optional, e.g. pc, pack)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = barcode,
                    onValueChange = { barcode = it },
                    label = { Text("Barcode / QR (optional)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onAddToCart(name, parsedPrice, parsedQty, unit, barcode) },
                enabled = canSave,
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Add to Cart", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun PosCheckoutDialog(
    total: Double,
    itemCount: Int,
    onDismiss: () -> Unit,
    onConfirmSale: (tendered: Double, change: Double) -> Unit
) {
    var tenderedInput by remember { mutableStateOf(total.roundToInt().toString()) }
    val tendered = tenderedInput.toDoubleOrNull() ?: 0.0
    val change = tendered - total
    val quickAmounts = listOf(20.0, 50.0, 100.0, 200.0, 500.0, 1000.0)

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        title = { Text("Checkout ($itemCount items)", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Amount Due", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = formatPeso(total),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }

                OutlinedTextField(
                    value = tenderedInput,
                    onValueChange = { input ->
                        if (input.matches(Regex("""^\d*\.?\d*$"""))) tenderedInput = input
                    },
                    label = { Text("Cash Tendered (₱)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        AssistChip(
                            onClick = { tenderedInput = if (total % 1.0 == 0.0) total.roundToInt().toString() else String.format(Locale.US, "%.2f", total) },
                            label = { Text("Exact") }
                        )
                    }
                    items(quickAmounts) { amt ->
                        AssistChip(
                            onClick = { tenderedInput = amt.roundToInt().toString() },
                            label = { Text("₱${amt.roundToInt()}") }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Change", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        text = if (change >= 0) formatPeso(change) else "Short ${formatPeso(-change)}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (change >= 0) Color(0xFF0B5E38) else MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirmSale(tendered, change) },
                enabled = tendered >= total && total > 0.0,
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Complete Sale", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
