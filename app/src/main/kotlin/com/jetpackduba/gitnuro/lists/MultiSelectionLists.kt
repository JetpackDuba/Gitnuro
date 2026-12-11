package com.jetpackduba.gitnuro.lists

import com.jetpackduba.gitnuro.common.OS
import com.jetpackduba.gitnuro.common.currentOs
import kotlin.math.max
import kotlin.math.min

fun <T> getEntriesToSelect(
    listItems: List<T>,
    selectedItems: List<T>,
    newSelectedItem: T,
    isCtrlPressed: Boolean,
    isMetaPressed: Boolean,
    isShiftPressed: Boolean,
): List<T> {
    return when {
        isShiftPressed -> {
            val entries =
                getEntriesInBetween(
                    listItems,
                    selectedItems,
                    newSelectedItem,
                )

            entries
        }
        currentOs == OS.MAC && isMetaPressed || isCtrlPressed -> {
            val isAlreadyPresent = selectedItems.contains(newSelectedItem)

            if (isAlreadyPresent) {
                selectedItems - newSelectedItem
            } else {
                selectedItems + newSelectedItem
            }
        }

        else -> listOf(newSelectedItem)
    }
}

fun <T> getEntriesInBetween(
    listItems: List<T>,
    selectedItems: List<T>,
    newSelectedItem: T
): List<T> {
    val last = selectedItems.lastOrNull()

    return if (last == null) {
        listOf(newSelectedItem)
    } else {
        // Should always be uncommitted diff at this point
        val lastItemIndex = listItems.indexOfFirst { it == last }
        val selectedItemIndex = listItems.indexOf(newSelectedItem)

        val entriesToSelect =
            listItems.subList(min(lastItemIndex, selectedItemIndex), max(lastItemIndex, selectedItemIndex) + 1)

        (selectedItems + entriesToSelect).toSet().toList()
    }
}
