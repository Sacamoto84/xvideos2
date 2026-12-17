package com.client.xvideos.common.ui

import com.client.xvideos.common.theme.Theme
import com.client.xvideos.common.ui.adaptive.adaptiveContentWidth

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList

/**
 * Нижний ряд вкладок с иконками. Общий для разделов L, R и X.
 *
 * Раньше существовал в двух экземплярах: `l/ui/screens/TabRow.kt` и
 * `r/ui/explorer/top/TabRow.kt`. Отличались они двумя вещами — R-версия
 * принимала [ImmutableList] вместо `List` и умела вешать `testTag`. При этом
 * принадлежность файлов разделам была фиктивной: L-версию вызывали экраны R и
 * X, а R-версию — экран L. Здесь оставлена R-версия как надмножество, и файл
 * лежит там, где ему место.
 *
 * [ImmutableList] в сигнатуре не косметика: обычный `List` для Compose
 * нестабилен, и вызов перекомпоновывался чаще, чем нужно.
 *
 * @param overlay значок поверх иконки вкладки по её номеру (точки числа
 *   колонок). Один параметр вместо прежних шести слотов `overlay0`…`overlay5`.
 * @param tags тестовые теги вкладок. Пустой список — теги не навешиваются,
 *   поведение ровно как у прежней L-версии.
 * @param tooltips подсказки вкладок по номеру: всплывают по долгому нажатию и
 *   служат описанием значка. Пустой список — подсказок нет, как раньше.
 * @param limitContentWidth ограничивает ширину ряда вкладок на широких экранах.
 */
@Composable
fun TabRow(
    titlesIcon: ImmutableList<ImageVector>,
    onChangeState: (Int) -> Unit,
    value: Int,
    containerColor: Color = Theme.background,
    overlay: @Composable (index: Int) -> Unit = {},
    tags: ImmutableList<String> = persistentListOf(),
    tooltips: ImmutableList<String> = persistentListOf(),
    limitContentWidth: Boolean = true,
) {

    val haptic = LocalHapticFeedback.current

    var state by remember(value) { mutableIntStateOf(value) }
    val selectedIndex = if (titlesIcon.isEmpty()) 0 else state.coerceIn(0, titlesIcon.lastIndex)

    // Фон и разделитель занимают всю ширину.
    // Цвет рисует внешний Box, а не сам ряд: при прозрачном ряде цвет не
    // ложится дважды. Разделитель ряда выключен и нарисован первым в Box:
    // индикатор лежит поверх него, как и прежде.
    Box(modifier = Modifier.background(containerColor)) {
        HorizontalDivider(modifier = Modifier.align(Alignment.BottomCenter))
        if (titlesIcon.isEmpty()) return@Box
        SecondaryTabRow(
            modifier = Modifier
                .then(if (limitContentWidth) Modifier.adaptiveContentWidth() else Modifier)
                .height(48.dp),
            selectedTabIndex = selectedIndex,
            containerColor = Color.Transparent,
            contentColor = Color.White,
            indicator = {
                TabRowDefaults.SecondaryIndicator(
                    Modifier.tabIndicatorOffset(selectedIndex, matchContentSize = false),
                    height = 4.dp,
                    color = Theme.R.colorRed
                )
            },
            divider = {}
        ) {
            titlesIcon.forEachIndexed { index, item ->
                val tooltip = tooltips.getOrElse(index) { "" }
                val tag = tags.getOrNull(index)
                HintTooltip(text = tooltip, modifier = Modifier.background(Color.Transparent)) {
                    Tab(
                        modifier = Modifier.then(
                            if (tag != null) {
                                Modifier.testTag(tag)
                            } else
                                Modifier
                        ),
                        selected = index == selectedIndex,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            state = index
                            onChangeState.invoke(index)
                        },
                        icon = {
                            Box {
                                Icon(
                                    item, contentDescription = tooltip.ifEmpty { null },
                                    tint = if (index == state) Color.White else Color.Gray,
                                    modifier = Modifier.size(24.dp)
                                )
                                // Оверлей (точки числа колонок) — вплотную справа от
                                // верхнего края иконки, а не в углу вкладки: на широкой
                                // вкладке угол далеко от иконки. offset не меняет размер,
                                // иконка остаётся по центру вкладки.
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = 26.dp, y = (-8).dp)
                                ) {
                                    overlay(index)
                                }
                            }
                        }
                    )
                }
            }
        }
    }
}

@Preview
@Composable
fun TabRowPreview() {
    val previewIcons = listOf(
        Icons.Outlined.Movie,
        Icons.Outlined.Image,
        Icons.Outlined.Person,
        Icons.Outlined.Group,
        Icons.Outlined.BookmarkBorder
    )
    TabRow(previewIcons.toPersistentList(), onChangeState = {}, 2)
}
