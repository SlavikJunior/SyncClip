package io.github.slavikjunior.syncclip.feature.settings.impl.presentation.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.github.slavikjunior.syncclip.core.designsystem.component.SyncClipIcon
import io.github.slavikjunior.syncclip.core.designsystem.component.SyncClipIconKind
import io.github.slavikjunior.syncclip.core.designsystem.theme.SyncClipSpacing
import io.github.slavikjunior.syncclip.core.designsystem.theme.SyncClipTheme
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.model.CategoryItem
import io.github.slavikjunior.syncclip.feature.settings.impl.presentation.state.DeviceIntent
import org.jetbrains.compose.resources.stringResource
import syncclip.feature.settings.impl.generated.resources.Res
import syncclip.feature.settings.impl.generated.resources.settings_category_add
import syncclip.feature.settings.impl.generated.resources.settings_category_delete
import syncclip.feature.settings.impl.generated.resources.settings_category_name
import syncclip.feature.settings.impl.generated.resources.settings_category_preset
import syncclip.feature.settings.impl.generated.resources.settings_cancel

/** US-023: список категорий и создание кастомной. */
@Composable
internal fun SettingsCategoriesSection(
    categories: List<CategoryItem>,
    draft: String,
    isBusy: Boolean,
    onIntent: (DeviceIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = scheme.surface,
        border = BorderStroke(1.dp, scheme.outlineVariant),
    ) {
        Column {
            categories.forEachIndexed { index, category ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = SyncClipSpacing.md, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(SyncClipSpacing.sm),
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(Color(category.color)),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = category.name,
                            style = MaterialTheme.typography.titleSmall,
                            color = scheme.onSurface,
                        )
                        if (category.isPreset) {
                            Text(
                                text = stringResource(Res.string.settings_category_preset),
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                    }
                    IconButton(
                        onClick = { onIntent(DeviceIntent.DeleteCategory(category.id)) },
                        // Пресеты засеиваются заново при каждой подписке на
                        // каталог: удаление откатывалось, а связи с записями
                        // уже терялись. Поэтому удалять можно только свои.
                        enabled = !isBusy && !category.isPreset,
                    ) {
                        SyncClipIcon(
                            kind = SyncClipIconKind.CLOSE,
                            contentDescription = stringResource(Res.string.settings_category_delete),
                            tint = scheme.onSurfaceVariant,
                            size = 16.dp,
                        )
                    }
                }
                if (index < categories.lastIndex) {
                    HorizontalDivider(color = scheme.outlineVariant)
                }
            }
            Column(
                modifier = Modifier.padding(SyncClipSpacing.md),
                verticalArrangement = Arrangement.spacedBy(SyncClipSpacing.sm),
            ) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { onIntent(DeviceIntent.CategoryDraftChanged(it)) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(text = stringResource(Res.string.settings_category_name)) },
                    singleLine = true,
                    enabled = !isBusy,
                )
                Button(
                    onClick = { onIntent(DeviceIntent.CreateCategory) },
                    enabled = !isBusy && draft.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(text = stringResource(Res.string.settings_category_add))
                }
            }
        }
    }
}

@Preview(widthDp = 420)
@Composable
private fun SettingsCategoriesSectionPreview() {
    SyncClipTheme {
        SettingsCategoriesSection(
            categories = listOf(
                CategoryItem("1", "Work", 0xFF2F6FED, isPreset = true),
                CategoryItem("2", "Notes", 0xFF2E9E5B, isPreset = false),
            ),
            draft = "",
            isBusy = false,
            onIntent = {},
        )
    }
}
