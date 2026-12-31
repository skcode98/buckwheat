package com.danilkinkin.buckwheat.history

import android.annotation.SuppressLint
import androidx.compose.animation.*
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.*
import com.danilkinkin.buckwheat.data.entities.Transaction
import com.danilkinkin.buckwheat.ui.LocalReduceMotion
import java.math.BigDecimal
import java.time.LocalDate

data class RowEntity(
    val key: String,
    val day: LocalDate,
    val transactions: List<Transaction>,
    val firstTransactionIndex: Int = 0,
    var dayTotal: BigDecimal? = null,
)

internal data class AnimatedDispatch(
    val items: List<AnimatedItem<RowEntity>>,
    val consumedFirstInject: Boolean,
)

internal fun dispatchAnimatedItems(
    oldList: List<AnimatedItem<RowEntity>>,
    newList: List<RowEntity>,
    firstInject: Boolean,
): AnimatedDispatch {
    val oldKeyToIndex = HashMap<String, Int>()
    oldList.forEachIndexed { index, item -> oldKeyToIndex[item.item.key] = index }

    val consumedOld = BooleanArray(oldList.size)
    val compositeList = ArrayList<AnimatedItem<RowEntity>>(newList.size)
    val oldIndexOfComposite = ArrayList<Int>(newList.size)

    newList.forEach { row ->
        val oldIndex = oldKeyToIndex[row.key]
        if (oldIndex != null && !consumedOld[oldIndex]) {
            consumedOld[oldIndex] = true
            val oldItem = oldList[oldIndex]
            // Replace changed rows with a new AnimatedItem instead of mutating `item`:
            // state.value must see a different element to recompose, otherwise a new
            // spend added to an already-visible day card stays hidden until reopen.
            val animated = if (oldItem.item != row) {
                AnimatedItem(
                    visibility = oldItem.visibility,
                    item = row,
                    id = oldItem.id,
                )
            } else {
                oldItem
            }
            animated.visibility.targetState = true
            compositeList.add(animated)
            oldIndexOfComposite.add(oldIndex)
        } else {
            val animated = AnimatedItem(
                visibility = MutableTransitionState(firstInject),
                row,
            )
            animated.visibility.targetState = true
            compositeList.add(animated)
            oldIndexOfComposite.add(-1)
        }
    }

    for (oldIndex in oldList.indices) {
        if (!consumedOld[oldIndex]) {
            val animated = oldList[oldIndex]
            animated.visibility.targetState = false
            val nextKept = oldIndexOfComposite.indexOfFirst { it > oldIndex }
            val insertAt = if (nextKept < 0) compositeList.size else nextKept
            compositeList.add(insertAt, animated)
            oldIndexOfComposite.add(insertAt, -1)
        }
    }

    return AnimatedDispatch(items = compositeList, consumedFirstInject = firstInject)
}

@Suppress("UpdateTransitionLabel", "TransitionPropertiesLabel")
@SuppressLint("ComposableNaming", "UnusedTransitionTargetStateParameter")
fun LazyListScope.animatedItemsIndexed(
    state: List<AnimatedItem<RowEntity>>,
    enterTransition: EnterTransition = expandVertically(),
    exitTransition: ExitTransition = shrinkVertically(),
    itemContent: @Composable LazyItemScope.(index: Int, item: RowEntity) -> Unit
) {
    items(
        state.size,
        { keyIndex: Int -> state[keyIndex].id }
    ) { index ->

        val item = state[index]

        key(item.id) {
            val reduceMotion = LocalReduceMotion.current
            AnimatedVisibility(
                visibleState = item.visibility,
                enter = if (reduceMotion) EnterTransition.None else enterTransition,
                exit = if (reduceMotion) ExitTransition.None else exitTransition
            ) {
                itemContent(index, item.item)
            }
        }
    }
}

@Composable
fun updateAnimatedItemsState(
    newList: List<RowEntity>
): State<List<AnimatedItem<RowEntity>>> {

    val state = remember { mutableStateOf(emptyList<AnimatedItem<RowEntity>>()) }
    val firstInject = remember { mutableStateOf(true) }

    DisposableEffect(Unit) {
        state.value = emptyList()
        onDispose {
        }
    }

    LaunchedEffect(newList) {
        if (state.value == newList) {
            return@LaunchedEffect
        }
        val dispatch = dispatchAnimatedItems(
            oldList = state.value.toList(),
            newList = newList,
            firstInject = firstInject.value,
        )

        if (state.value != dispatch.items) {
            state.value = dispatch.items
        }
        firstInject.value = false
        if (dispatch.consumedFirstInject) {
            state.value = state.value.filter { it.visibility.targetState }
        }
    }

    return state
}

private var animatedItemIdCounter = 0L

data class AnimatedItem<T>(
    val visibility: MutableTransitionState<Boolean>,
    var item: T,
    val id: Long = animatedItemIdCounter++,
) {

    override fun hashCode(): Int {
        return item?.hashCode() ?: 0
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as AnimatedItem<*>

        return item == other.item
    }
}
