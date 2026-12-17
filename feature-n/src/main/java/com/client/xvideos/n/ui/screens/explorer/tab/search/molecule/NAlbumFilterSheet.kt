package com.client.xvideos.n.ui.screens.explorer.tab.search.molecule

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.PopupProperties
import com.client.xvideos.n.model.*
import com.client.xvideos.n.ui.model.hasValidPageRange

private val accent = Color(0xFFFF7797)
private val surface = Color(0xFF303035)
private val muted = Color(0xFFBCBCC4)
private val corners = RoundedCornerShape(12.dp)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NAlbumFilterSheet(
    initialFilter: NAlbumFilter,
    onDismiss: () -> Unit,
    onApply: (NAlbumFilter) -> Unit,
    loadTagPage: suspend (NTagType, NTagSort, Int) -> Result<NTagPage>,
    findTags: suspend (String, NTagType) -> Result<List<NTag>>,
    onResetQuery: () -> Unit,
    searchContent: @Composable (apply: () -> Unit) -> Unit
) {
    var draft by rememberSaveable { mutableStateOf(initialFilter) }
    var catalog by rememberSaveable { mutableStateOf(false) }
    var expanded by rememberSaveable { mutableStateOf(initialFilter.summary.isNotEmpty()) }
    val scroll = rememberScrollState()
    val apply = { if (draft.hasValidPageRange) onApply(draft) }
    val close = { if (catalog) catalog = false else onDismiss() }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
        ),
        containerColor = Color(0xFF202024),
        contentColor = Color.White,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        dragHandle = {
            Box(Modifier.padding(vertical = 10.dp).size(40.dp, 4.dp).background(muted, corners))
        }
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (catalog) "Каталог тегов" else "Поиск и фильтры",
                    Modifier.weight(1f), style = MaterialTheme.typography.titleLarge
                )
                IconButton(onClick = close) {
                    Icon(Icons.Default.Close, if (catalog) "К фильтрам" else "Закрыть")
                }
            }
            if (catalog) {
                NTagCatalog(
                    selectedTags = draft.tags,
                    onTagChange = { tag, excluded ->
                        val others = draft.tags.filterNot { it.tag.id == tag.id }
                        draft = draft.copy(tags = if (excluded == null) others else others + NTagCondition(tag, excluded))
                    },
                    loadPage = loadTagPage,
                    findTags = findTags,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = close, modifier = Modifier.fillMaxWidth()) { Text("К фильтрам", color = accent) }
            } else {
                Column(
                    Modifier.weight(1f, fill = false).verticalScroll(scroll).padding(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    searchContent(apply)
                    SortRow(draft.sort) { draft = draft.copy(sort = it) }
                    TagRows(draft.tags, { draft = draft.copy(tags = it) }, { catalog = true })
                    HorizontalDivider(color = Color(0xFF39393E))
                    Row(
                        Modifier.fillMaxWidth().clickable { expanded = !expanded }.heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Ограничения", Modifier.weight(1f))
                        Text(draft.summary, fontSize = 13.sp, color = muted)
                        Icon(if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, null)
                    }
                    if (expanded) {
                        LimitFields(draft) { draft = it }
                    }
                }
                HorizontalDivider(color = Color(0xFF39393E))
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextButton(onClick = {
                        draft = NAlbumFilter.DEFAULT
                        expanded = false
                        onResetQuery()
                    }) { Text("Сбросить всё", color = Color.White) }
                    Button(
                        onClick = apply,
                        enabled = draft.hasValidPageRange,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        shape = corners,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEB2859), contentColor = Color.White)
                    ) { Text("Применить") }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SortRow(sort: NSortType, onChange: (NSortType) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Сортировка", Modifier.weight(1f))
        Box {
            TextButton(
                onClick = { open = true }, shape = corners,
                colors = ButtonDefaults.textButtonColors(containerColor = surface, contentColor = Color.White)
            ) {
                Text(sort.title)
                Icon(Icons.Default.KeyboardArrowDown, null)
            }
            DropdownMenu(
                expanded = open,
                onDismissRequest = { open = false },
                // Пока открыта клавиатура, фокус должен оставаться у поля ввода.
                properties = PopupProperties(focusable = !WindowInsets.isImeVisible)
            ) {
                NSortType.entries.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option.title, color = if (option == sort) accent else LocalContentColor.current) },
                        onClick = {
                            open = false
                            onChange(option)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun TagRows(tags: List<NTagCondition>, onChange: (List<NTagCondition>) -> Unit, onAdd: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Теги", Modifier.weight(1f))
        if (tags.isNotEmpty()) Text("Выбрано ${tags.size}", color = muted, fontSize = 14.sp)
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        tags.forEach { condition ->
            val tint = if (condition.excluded) Color.White else Color(0xFFFFB6C6)
            val sign = if (condition.excluded) "−" else "+"
            Row(
                Modifier.background(if (condition.excluded) surface else Color(0xFF49303C), corners),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "$sign ${condition.tag.name}",
                    Modifier.weight(1f, fill = false).clickable {
                        onChange(tags.map { if (it == condition) it.copy(excluded = !it.excluded) else it })
                    }.padding(start = 10.dp, top = 10.dp, bottom = 10.dp),
                    color = tint, fontSize = 15.sp
                )
                IconButton(onClick = { onChange(tags - condition) }, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Default.Close, "Удалить ${condition.tag.name}", Modifier.size(17.dp), tint = tint)
                }
            }
        }
        OutlinedButton(onClick = onAdd, shape = corners) { Text("+ Добавить", color = accent) }
    }
}

private val NAlbumFilter.summary: String
    get() = buildList {
        when {
            minPages != null && maxPages != null -> add("$minPages–$maxPages стр.")
            minPages != null -> add("от $minPages стр.")
            maxPages != null -> add("до $maxPages стр.")
        }
        minFavorites?.let { add("♥ от $it") }
    }.joinToString(" · ")

@Composable
private fun LimitFields(draft: NAlbumFilter, onChange: (NAlbumFilter) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LimitField("Страниц от", draft.minPages) { onChange(draft.copy(minPages = it)) }
        LimitField("До", draft.maxPages) { onChange(draft.copy(maxPages = it)) }
        LimitField("Избранное от", draft.minFavorites) { onChange(draft.copy(minFavorites = it)) }
    }
    if (!draft.hasValidPageRange) {
        Text("Укажите положительный диапазон страниц от меньшего к большему.", color = accent)
    }
}

@Composable
private fun RowScope.LimitField(label: String, value: Int?, onChange: (Int?) -> Unit) {
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, color = muted, fontSize = 13.sp, lineHeight = 16.sp, minLines = 2)
        NFilterNumberField(value, null, onChange, Modifier.fillMaxWidth())
    }
}
