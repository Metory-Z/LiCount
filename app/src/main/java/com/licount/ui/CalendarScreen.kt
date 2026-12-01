package com.licount.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.licount.data.Category
import com.licount.data.TimeUtils
import com.licount.data.Transaction
import java.util.Calendar
import java.util.Locale

/**
 * 日历页：整块卡片内的月历网格，每格显示当天支出（无支出但有收入时显示收入），
 * 下方另有一张独立的「分类日均」卡（当月支出最高的 3 个分类，按整月天数摊到每天）。
 * 可切换月份；点击某天用全宽底部弹层展示当天明细，明细沿用流水页的记录卡片与编辑/删除能力。
 * 点某一笔时在该行就地展开编辑卡，当天其他记录保持原位，不会把明细弹层收起。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarScreen(
    transactions: List<Transaction>,
    categoryCounts: Map<String, Int>,
    onDelete: (Transaction) -> Unit,
    onEdit: (Transaction) -> Unit,
    onAdd: (amountFen: Long, category: String, note: String, timestamp: Long) -> Unit,
    modifier: Modifier = Modifier,
    bottomInset: Dp = 0.dp,
    /** 当前是否正停在日历页；切回来时自动回到当前月。 */
    active: Boolean = true
) {
    // 不缓存「今天」：App 常驻跨天/跨月后，今天高亮与「不能给未来记账」仍然正确
    val now = Calendar.getInstance()
    var year by rememberSaveable { mutableStateOf(now.get(Calendar.YEAR)) }
    var month by rememberSaveable { mutableStateOf(now.get(Calendar.MONTH)) } // 0-based
    var selectedDay by rememberSaveable { mutableStateOf(0) }
    // Transaction 不是 Parcelable，编辑中的记录只留在组合里；切 tab 已由 Pager 常驻保住
    var editing by remember { mutableStateOf<Transaction?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    val defaultCategory = remember(categoryCounts) {
        categoryCounts.maxByOrNull { it.value }?.key ?: Category.presets[0].key
    }

    // 切回日历页、或系统日期跨到新的月份时，自动回到当前月。
    // rememberSaveable 会把手动翻到的月份一直留着，跨月后看到的仍是旧日历；
    // 用户停留在这一页翻月时这三个 key 都不变，不会被强行拉回。
    LaunchedEffect(active, now.get(Calendar.YEAR), now.get(Calendar.MONTH)) {
        if (active) {
            val c = Calendar.getInstance()
            year = c.get(Calendar.YEAR)
            month = c.get(Calendar.MONTH)
            selectedDay = 0
            editing = null
            adding = false
        }
    }

    // 当前所选月份的全部记录，按「日」分组
    val byDay = remember(transactions, year, month) {
        val cal = Calendar.getInstance()
        transactions.filter { tx ->
            cal.timeInMillis = tx.timestamp
            cal.get(Calendar.YEAR) == year && cal.get(Calendar.MONTH) == month
        }.groupBy { tx ->
            cal.timeInMillis = tx.timestamp
            cal.get(Calendar.DAY_OF_MONTH)
        }
    }

    val firstDay = remember(year, month) {
        Calendar.getInstance().apply {
            clear()
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month)
            set(Calendar.DAY_OF_MONTH, 1)
        }
    }
    val daysInMonth = firstDay.getActualMaximum(Calendar.DAY_OF_MONTH)
    val leadingBlanks = firstDay.get(Calendar.DAY_OF_WEEK) - 1 // 周日为第 0 列
    val weekCount = ((leadingBlanks + daysInMonth + 6) / 7).coerceAtMost(6)
    val isCurrentMonth = year == now.get(Calendar.YEAR) && month == now.get(Calendar.MONTH)
    val today = now.get(Calendar.DAY_OF_MONTH)

    // 本月合计首页已经有了，日历页只留一个日历专属的洞察：各分类平均每天花多少。
    // 分母统一用「当月自然天数」，而不是该分类有支出的天数——否则房租这种
    // 只记了一天的分类会以整笔金额霸占榜首，日均就失去意义了。
    // 所有分类分母相同，所以排名与分类总额一致，但展示的是日均量级而非总额。
    val topCategoryAverages = remember(byDay, daysInMonth) {
        val totals = mutableMapOf<String, Long>()
        byDay.values.forEach { txs ->
            txs.forEach { tx ->
                if (tx.amountFen > 0) {
                    totals[tx.category] = (totals[tx.category] ?: 0L) + tx.amountFen
                }
            }
        }
        totals.map { (key, sum) ->
            CategoryDailyAverage(key, sum / daysInMonth, sum)
        }.sortedByDescending { it.averageFen }.take(3)
    }

    fun shiftMonth(delta: Int) {
        val cal = Calendar.getInstance().apply {
            clear()
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month + delta)
            set(Calendar.DAY_OF_MONTH, 1)
        }
        year = cal.get(Calendar.YEAR)
        month = cal.get(Calendar.MONTH)
        selectedDay = 0
        editing = null
        adding = false
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp)
            .padding(top = 8.dp, bottom = bottomInset + 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 月份头、星期、网格装进同一张卡，元素不再散落在近背景色上。
        // 页面 14dp / 卡内 8dp 是为了把宽度尽量让给 7 列格子，避免金额被裁。
        // 主卡沿用 DashboardCard 默认的 32dp 大卡圆角，与首页 / 统计一致。
        DashboardCard(
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // 标题居中，箭头紧挨标题，而不是被 SpaceBetween 顶到屏幕两端
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    IconButton(onClick = { shiftMonth(-1) }, modifier = Modifier.size(36.dp)) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = "上个月",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Text(
                        "${year}年${month + 1}月",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 20.dp)
                    )
                    IconButton(onClick = { shiftMonth(1) }, modifier = Modifier.size(36.dp)) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = "下个月",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                // 星期标题：周末用主色淡字区分
                Row(modifier = Modifier.fillMaxWidth()) {
                    listOf("日", "一", "二", "三", "四", "五", "六").forEachIndexed { i, label ->
                        val weekend = i == 0 || i == 6
                        Text(
                            label,
                            modifier = Modifier.weight(1f),
                            textAlign = TextAlign.Center,
                            fontSize = 11.sp,
                            fontWeight = if (weekend) FontWeight.Medium else FontWeight.Normal,
                            color = if (weekend) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.8f)
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }

                // 网格：行距收紧到 2dp，格子高度一致，日期统一在同一水平线上。
                // 这里固定 fontScale = 1：格子尺寸是 dp，若让 sp 跟随系统字体缩放，
                // 大字体下文字会放大而格子不变，金额必然溢出被裁。
                val baseDensity = LocalDensity.current
                val gridDensity = remember(baseDensity) { Density(baseDensity.density, 1f) }
                CompositionLocalProvider(LocalDensity provides gridDensity) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        for (week in 0 until weekCount) {
                            Row(modifier = Modifier.fillMaxWidth()) {
                                for (dow in 0..6) {
                                    val day = week * 7 + dow - leadingBlanks + 1
                                    if (day !in 1..daysInMonth) {
                                        Spacer(Modifier.weight(1f).height(58.dp))
                                    } else {
                                        DayCell(
                                            day = day,
                                            txs = byDay[day].orEmpty(),
                                            isToday = isCurrentMonth && day == today,
                                            isSelected = selectedDay == day,
                                            onClick = {
                                                selectedDay = day
                                                editing = null
                                                adding = false
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 独立的「分类日均」块：本月支出/收入首页已有，这里不重复。
        // 只列出日均最高的 3 个分类，并给出当月总额方便核对；分母口径写在脚注里。
        DashboardCard(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "分类日均 · 前 3",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (topCategoryAverages.isEmpty()) {
                    EmptyHint("该月还没有支出记录")
                } else {
                    // 极小金额整除后可能是 0，兜底 1 避免比例条出现 0/0 = NaN
                    val ceiling = topCategoryAverages.first().averageFen.coerceAtLeast(1L)
                    topCategoryAverages.forEach { item ->
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    CategoryGlyphs.byKey(item.key),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    Category.byKey(item.key).label,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    "¥${formatMoney(item.averageFen)}",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false,
                                    color = MaterialTheme.colorScheme.error
                                )
                                Text(
                                    "/天",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            // 相对最高分类的细条，三个分类的量级一眼可比
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .padding(start = 26.dp)
                                    .background(
                                        MaterialTheme.colorScheme.surfaceContainerHigh,
                                        SquircleCapsule
                                    )
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(
                                            (item.averageFen.toFloat() / ceiling)
                                                .coerceIn(0f, 1f)
                                        )
                                        .height(4.dp)
                                        .background(
                                            MaterialTheme.colorScheme.primary,
                                            SquircleCapsule
                                        )
                                )
                            }
                            Text(
                                "当月共 ¥${formatMoney(item.totalFen)}",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 26.dp)
                            )
                        }
                    }
                    Text(
                        "按 ${month + 1} 月共 $daysInMonth 天平均计算",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    // 某天明细：全宽底部弹层，记录卡片不再被塞进窄对话框里挤压变形。
    // 一次展开到全高：编辑卡本身就比较高，若停在半展开状态，展开后其他记录
    // 会被挤出可视区，看起来又像「其他项收回去」。
    if (selectedDay > 0) {
        val dayTxs = byDay[selectedDay].orEmpty()
        val dayExpense = dayTxs.filter { it.amountFen > 0 }.sumOf { it.amountFen }
        val dayIncome = dayTxs.filter { it.amountFen < 0 }.sumOf { -it.amountFen }
        // 补记落在所选那天的零点：日期准确，也不会伪造一个「昨天 16:00 实际消费」的假时刻。
        // 零点记录在流水/明细里只显示日期并标注「补记」（见 formatDate）。
        val addTimestamp = remember(year, month, selectedDay) {
            Calendar.getInstance().apply {
                clear()
                set(Calendar.YEAR, year)
                set(Calendar.MONTH, month)
                set(Calendar.DAY_OF_MONTH, selectedDay)
            }.timeInMillis
        }
        val canAdd = remember(year, month, selectedDay) {
            Calendar.getInstance().apply {
                clear()
                set(Calendar.YEAR, year)
                set(Calendar.MONTH, month)
                set(Calendar.DAY_OF_MONTH, selectedDay)
            }.timeInMillis <= TimeUtils.dayStart(System.currentTimeMillis())
        }
        ModalBottomSheet(
            onDismissRequest = {
                selectedDay = 0
                editing = null
                adding = false
            },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            shape = SquircleTopShape(CardCorner),
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "${month + 1}月${selectedDay}日 · ${dayTxs.size} 笔",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "支出 ${formatMoney(dayExpense)}",
                        fontSize = 12.sp,
                        maxLines = 1,
                        softWrap = false,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "收入 ${formatMoney(dayIncome)}",
                        fontSize = 12.sp,
                        maxLines = 1,
                        softWrap = false,
                        textAlign = TextAlign.End,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                }

                // 补记：日期已由所选那天锁定，改日期可用表单里的左右箭头
                if (adding && canAdd) {
                    EditTransactionDialog(
                        tx = Transaction(
                            id = 0L,
                            amountFen = 0L,
                            category = defaultCategory,
                            note = "",
                            timestamp = addTimestamp
                        ),
                        categoryCounts = categoryCounts,
                        embedded = true,
                        isNew = true,
                        initialTimestamp = addTimestamp,
                        onDismiss = { adding = false },
                        onConfirm = { created ->
                            onAdd(
                                created.amountFen,
                                created.category,
                                created.note,
                                created.timestamp
                            )
                            adding = false
                        }
                    )
                } else if (canAdd) {
                    FilledTonalButton(
                        onClick = {
                            editing = null
                            adding = true
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            AppGlyphs.plus,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("补记一笔", fontSize = 14.sp)
                    }
                } else {
                    Text(
                        "不能给未来的日期记账",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }

                if (dayTxs.isEmpty()) {
                    EmptyHint(
                        "这一天还没有记录",
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    dayTxs.forEach { tx ->
                        if (editing?.id == tx.id) {
                            // 就地展开编辑卡：当天其他记录保持原位，明细弹层不再整个收起
                            EditTransactionDialog(
                                tx = tx,
                                categoryCounts = categoryCounts,
                                embedded = true,
                                onDismiss = { editing = null },
                                onConfirm = { updated ->
                                    onEdit(updated)
                                    editing = null
                                }
                            )
                        } else {
                            RecordRow(
                                tx = tx,
                                onClick = {
                                    adding = false
                                    editing = tx
                                },
                                onDelete = {
                                    if (editing?.id == tx.id) editing = null
                                    onDelete(tx)
                                }
                            )
                        }
                    }
                }
            }
        }
    }

}

/** 月历里的单个日期格。内容高度固定，保证有/无金额的格子日期不会上下跳动。 */
@Composable
private fun RowScope.DayCell(
    day: Int,
    txs: List<Transaction>,
    isToday: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val expense = txs.filter { it.amountFen > 0 }.sumOf { it.amountFen }
    val income = txs.filter { it.amountFen < 0 }.sumOf { -it.amountFen }
    // 指示状态全部收进 24dp 日期徽章：整格铺灰会让「有记录」的日子连成马赛克墙，
    // 同时和「今天」圆徽章、「选中」整格底色抢同一块位置，还逼着格子用 8dp 特例圆角
    // 才不裁到金额文字。现在整格不裁剪、不填色，金额行彻底不受圆角影响。
    val badgeBg = when {
        isToday -> MaterialTheme.colorScheme.primary
        isSelected -> MaterialTheme.colorScheme.primaryContainer
        txs.isNotEmpty() -> MaterialTheme.colorScheme.surfaceContainerHigh
        else -> Color.Transparent
    }
    val badgeOutline = when {
        isSelected && isToday -> MaterialTheme.colorScheme.onPrimary
        isSelected -> MaterialTheme.colorScheme.primary
        else -> null
    }
    val dayColor = when {
        isToday -> MaterialTheme.colorScheme.onPrimary
        isSelected -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurface
    }

    // 读屏时把「几号 / 今天 / 已选中 / 有多少钱」合成一句，而不是让 TalkBack
    // 把日期数字和缩写金额拆成两个互不相干的节点念出来。
    val a11yText = buildString {
        append("${day}日")
        if (isToday) append("，今天")
        if (isSelected) append("，已选中")
        if (txs.isEmpty()) {
            append("，没有记录")
        } else {
            append("，${txs.size} 笔")
            if (expense > 0) append("，支出 ¥${formatMoney(expense)}")
            if (income > 0) append("，收入 ¥${formatMoney(income)}")
        }
    }

    // 默认 clickable 会铺一层矩形水波纹，整格 58dp 的方形灰底既压住金额，
    // 又和圆徽章不是一个语言；选中态已由日期徽章表达，这里不要 ripple。
    Box(
        modifier = Modifier
            .weight(1f)
            .height(58.dp)
            .padding(horizontal = 0.5.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = null,
                    indication = null,
                    role = Role.Button,
                    onClick = onClick
                )
                .semantics(mergeDescendants = true) {
                    contentDescription = a11yText
                    if (isSelected) stateDescription = "已选中"
                    else if (isToday) stateDescription = "今天"
                },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .background(badgeBg, SquircleCapsule)
                    .then(
                        badgeOutline?.let {
                            Modifier.border(1.5.dp, it, SquircleCapsule)
                        } ?: Modifier
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "$day",
                    fontSize = 13.sp,
                    maxLines = 1,
                    softWrap = false,
                    style = TextStyle(
                        lineHeight = 15.sp,
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                        lineHeightStyle = LineHeightStyle(
                            alignment = LineHeightStyle.Alignment.Center,
                            trim = LineHeightStyle.Trim.Both
                        )
                    ),
                    fontWeight = if (isToday) FontWeight.SemiBold else FontWeight.Normal,
                    color = dayColor
                )
            }
            Spacer(Modifier.height(2.dp))
            // 金额行只给最小高度、不写死高度：写死 14dp 时中文「万」或稍大的字体
            // 行高会超过它，溢出部分和上方日期圆叠在一起，看起来像被遮挡。
            // min 高度同时保证「无记录」的格子日期位置仍然对齐。
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                when {
                    expense > 0 -> DayAmount(
                        "-${shortMoney(expense)}",
                        MaterialTheme.colorScheme.error
                    )
                    income > 0 -> DayAmount(
                        "+${shortMoney(income)}",
                        MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

/**
 * 日历格子里空间有限，用整数 + 万 / k 缩写保证完整显示；
 * 精确金额在点开当天明细里看。最长形如「-99万 / -99k / -12.5」。
 */
/** 分类日均卡的一行数据：日均、当月总额（用于核对）。 */
private data class CategoryDailyAverage(
    val key: String,
    val averageFen: Long,
    val totalFen: Long
)

private fun shortMoney(fen: Long): String {
    val yuan = fen / 100.0
    return when {
        yuan >= 10000 -> String.format(Locale.US, "%.0f万", yuan / 10000)
        yuan >= 1000 -> String.format(Locale.US, "%.0fk", yuan / 1000)
        yuan >= 100 -> String.format(Locale.US, "%.0f", yuan)
        yuan % 1.0 == 0.0 -> String.format(Locale.US, "%.0f", yuan)
        else -> String.format(Locale.US, "%.1f", yuan)
    }
}

/**
 * 格子金额：先按 11sp 排版，一旦检测到横向溢出就自动降字号（最低 8sp），
 * 保证数字完整显示，而不是被格子裁掉半截。格子现在整格不裁剪、不填色，
 * 字号放大后仍有完整的降档空间。
 */
@Composable
private fun DayAmount(text: String, color: Color) {
    var fontSize by remember(text) { mutableStateOf(11.sp) }
    Text(
        text = text,
        color = color,
        fontSize = fontSize,
        maxLines = 1,
        softWrap = false,
        textAlign = TextAlign.Center,
        overflow = TextOverflow.Clip,
        style = TextStyle(
            platformStyle = PlatformTextStyle(includeFontPadding = false),
            lineHeightStyle = LineHeightStyle(
                alignment = LineHeightStyle.Alignment.Center,
                trim = LineHeightStyle.Trim.Both
            )
        ),
        modifier = Modifier.fillMaxWidth(),
        onTextLayout = { result ->
            if (result.didOverflowWidth && fontSize.value > 8f) {
                fontSize = (fontSize.value - 0.5f).sp
            }
        }
    )
}
