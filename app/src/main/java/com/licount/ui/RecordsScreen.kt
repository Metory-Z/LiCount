package com.licount.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.licount.data.TimeUtils
import com.licount.data.Transaction
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 流水列表页：按时间倒序列出全部记录，同一天的记录归为一组，
 * 组前插入椭圆形日期胶囊（如 11.19）；点击记录可修改，右侧按钮删除。
 */
@Composable
fun RecordsScreen(
    transactions: List<Transaction>,
    categoryCounts: Map<String, Int>,
    onDelete: (Transaction) -> Unit,
    onEdit: (Transaction) -> Unit,
    modifier: Modifier = Modifier,
    bottomInset: Dp = 0.dp,
    /** 当前是否正停在这一页；切回来时把列表带回顶部。 */
    active: Boolean = true
) {
    var editing by remember { mutableStateOf<Transaction?>(null) }
    val dateFormat = remember { SimpleDateFormat("MM.dd", Locale.US) }
    // groupBy 使用 LinkedHashMap，保留倒序输入的日期顺序
    val groups = remember(transactions) {
        transactions.groupBy { TimeUtils.dayStart(it.timestamp) }
    }

    // Pager 四个页面常驻，LazyColumn 的滚动位置会一直被保留：从首页记完一笔再切回来，
    // 若之前滑到过下面，就看不到刚记的那笔。这里显式持有 state，在「新增记录」和
    // 「重新进入本页」两个时机回到顶部；删除、编辑不触发，不会在列表中间乱跳。
    val listState = rememberLazyListState()
    var lastCount by remember { mutableStateOf(transactions.size) }
    LaunchedEffect(transactions.size) {
        if (transactions.size > lastCount) listState.scrollToItem(0)
        lastCount = transactions.size
    }
    LaunchedEffect(active) {
        if (active) listState.scrollToItem(0)
    }

    if (transactions.isEmpty()) {
        EmptyState(
            glyph = AppGlyphs.empty,
            title = "还没有记录",
            subtitle = "去首页记下第一笔吧",
            modifier = modifier.fillMaxSize()
        )
        return
    }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 20.dp, end = 20.dp, top = 8.dp,
                bottom = bottomInset + 12.dp
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            groups.forEach { (dayStart, dayTransactions) ->
                item(key = "day-$dayStart") {
                    DatePill(dateFormat.format(Date(dayStart)))
                }
                items(dayTransactions, key = { it.id }) { tx ->
                    RecordRow(
                        tx = tx,
                        onClick = { editing = tx },
                        onDelete = { onDelete(tx) }
                    )
                }
            }
        }

        editing?.let { tx ->
            EditTransactionDialog(
                tx = tx,
                categoryCounts = categoryCounts,
                onDismiss = { editing = null },
                onConfirm = { updated ->
                    onEdit(updated)
                    editing = null
                }
            )
        }
    }
}

/**
 * 日期分隔胶囊，居中显示，例如「11.19」。
 * 三档对比取中间：surfaceContainerHigh 与页面背景只差 0.015（隐形），
 * 主色实心又过于抢眼。最终用「表面色填充 + 细描边 + 深色字」的小型胶囊，
 * 靠边界而非色块来分组，不会把视线从记录上吸走。
 */
@Composable
private fun DatePill(label: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            modifier = Modifier
                .background(MaterialTheme.colorScheme.surface, SquircleCapsule)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, SquircleCapsule)
                .padding(horizontal = 12.dp, vertical = 4.dp),
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
