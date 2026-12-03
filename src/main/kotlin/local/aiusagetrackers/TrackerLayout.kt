package local.aiusagetrackers

enum class TrackerComponent(val caption: String, val help: String) {
    LABEL("Label", "Show the Label text in the status bar."),
    TOKENS("Usage in tokens", "Show the tracker token count in the status bar."),
    WEEKLY("Weekly usage percentage", "Show the tracker share of the estimated weekly token budget."),
    FIVE_HOUR("5-hour usage percentage", "Show the tracker share of the estimated five-hour token budget.");

    val reference: String get() = "$" + (ordinal + 1)
}

internal fun trackerComponentTexts(
    definition: TrackerDefinition, tokens: String, weekly: String?, fiveHour: String?, label: String = definition.name,
): Map<TrackerComponent, String?> = mapOf(
    TrackerComponent.LABEL to label.takeIf { definition.showsTrackerLabel() },
    TrackerComponent.TOKENS to (definition.tokenPrefix + tokens).takeIf { definition.showTokenCount },
    TrackerComponent.WEEKLY to weekly?.let { definition.weeklyPrefix + it },
    TrackerComponent.FIVE_HOUR to fiveHour?.let { definition.fiveHourPrefix + it },
)

internal class TrackerLayout(val order: List<TrackerComponent>, val separators: Map<TrackerComponent, String>) {
    fun orderKey() = order.joinToString(",") { it.name }

    fun expression(active: List<TrackerComponent>, custom: Boolean = true): String =
        order.filter { it in active }.mapIndexed { index, component ->
            val gap = if (index == 0) "" else separator(component, order.first { it in active }, index, custom)
            gap.replace("$", "$$") + "$" + (active.indexOf(component) + 1)
        }.joinToString("")

    fun separator(component: TrackerComponent, first: TrackerComponent, index: Int, custom: Boolean): String =
        if (custom && component in separators) separators.getValue(component)
        else if (index == 1 && first == TrackerComponent.LABEL) ": " else "|"

    fun replaceActive(active: List<TrackerComponent>, expression: String): TrackerLayout {
        val parsed = parse(active, expression)
        val newOrder = parsed.first.iterator()
        return TrackerLayout(order.map { if (it in active) newOrder.next() else it }, separators + parsed.second)
    }

    // The persistent form uses fixed component references; gaps precede their component.
    fun separatorKey(): String = TrackerComponent.entries.filter { it in separators }.joinToString("") {
        it.reference + separators.getValue(it).replace("$", "$$")
    }

    companion object {
        const val MAX_EXPRESSION = 200
        private val token = Regex("\\$\\$|\\$([1-4])(?!\\d)|\\$")

        fun of(tracker: TrackerDefinition): TrackerLayout {
            val order = if (tracker.trackerLayoutOrder.isEmpty()) {
                listOf(TrackerComponent.LABEL) + tracker.metricOrder.metrics.map {
                    when (it) {
                        TokenMetric.TOKENS -> TrackerComponent.TOKENS
                        TokenMetric.WEEKLY -> TrackerComponent.WEEKLY
                        TokenMetric.FIVE_HOUR -> TrackerComponent.FIVE_HOUR
                    }
                }
            } else tracker.trackerLayoutOrder.split(",").map(TrackerComponent::valueOf)
            require(order.size == 4 && order.toSet().size == 4) { "Invalid tracker component order" }
            val key = tracker.trackerLayoutSeparators
            require(key.length <= 4 * (MAX_EXPRESSION + 2) && key.none(Char::isISOControl)) {
                "Invalid tracker layout separators"
            }
            val markers = token.findAll(key).filter { it.value != "$$" }.toList()
            require(key.isEmpty() || markers.firstOrNull()?.range?.first == 0) { "Invalid tracker layout separators" }
            val separators = markers.mapIndexed { index, match ->
                val component = TrackerComponent.entries.getOrNull((match.groupValues[1].toIntOrNull() ?: 0) - 1)
                    ?: error("Invalid tracker layout separator reference")
                val end = markers.getOrNull(index + 1)?.range?.first ?: key.length
                component to key.substring(match.range.last + 1, end).replace("$$", "$")
            }.toMap()
            require(separators.size == markers.size) { "Repeated tracker layout separator reference" }
            return TrackerLayout(order, separators)
        }

        private fun parse(active: List<TrackerComponent>, expression: String): Pair<List<TrackerComponent>, Map<TrackerComponent, String>> {
            require(expression.length <= MAX_EXPRESSION && expression.none(Char::isISOControl)) {
                "Use one line of up to $MAX_EXPRESSION characters."
            }
            if (active.isEmpty() && expression.isEmpty()) return emptyList<TrackerComponent>() to emptyMap()
            val markers = token.findAll(expression).filter { it.value != "$$" }.toList()
            require(markers.size == active.size && markers.firstOrNull()?.range?.first == 0 &&
                markers.lastOrNull()?.range?.last == expression.lastIndex) { "Use each checked reference once, with separators between references." }
            val components = markers.map {
                active.getOrNull((it.groupValues[1].toIntOrNull() ?: 0) - 1)
                    ?: throw IllegalArgumentException("Use references shown beside the checked components.")
            }
            require(components.distinct().size == components.size) { "Use each reference only once." }
            val gaps = components.drop(1).mapIndexed { index, component ->
                component to expression.substring(markers[index].range.last + 1, markers[index + 1].range.first).replace("$$", "$")
            }.toMap()
            return components to gaps
        }
    }
}

