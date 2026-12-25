import AppIntents
import SwiftUI
import WidgetKit

@main
struct UphillWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "Tasks", provider: Provider()) { entry in
            TasksView(entry: entry)
        }
        .configurationDisplayName("Today's climb")
        .description("Tick off, edit and add today's tasks. Choose its colors in Uphill's Settings.")
        .supportedFamilies([.systemSmall, .systemMedium, .systemLarge])
        .contentMarginsDisabled()
    }
}

struct ToggleTask: AppIntent {
    static let title: LocalizedStringResource = "Tick a task"
    static let isDiscoverable = false

    @Parameter(title: "Task") var task: Int

    init() {}
    init(_ task: Int) { self.task = task }

    func perform() async throws -> some IntentResult {
        await TaskFile.toggle(task)
        return .result()
    }
}

struct Entry: TimelineEntry {
    let date: Date
    let tasks: [TaskFile.Task]
    var colors = [0x140C07, 0xF7EEE1, 0xF2A33A]

    init(date: Date, file: TaskFile) {
        self.date = date
        tasks = file.list(on: date)
        colors = file.colors(at: Self.minute(date))
    }

    static func minute(_ date: Date) -> Int { Calendar.current.component(.hour, from: date) * 60 + Calendar.current.component(.minute, from: date) }

    init(sample: [TaskFile.Task]) {
        date = .now
        tasks = sample
    }

    static let sample = Entry(sample: [
        .init(id: 2, title: "Write the report", weight: 2, done: false),
        .init(id: 1, title: "Morning walk", weight: 2, done: true, share: 1),
    ])
}

struct Provider: TimelineProvider {
    func placeholder(in context: Context) -> Entry { .sample }

    func getSnapshot(in context: Context, completion: @escaping (Entry) -> Void) {
        let now = Entry(date: .now, file: .load())
        completion(context.isPreview && now.tasks.isEmpty ? .sample : now)
    }

    /// Now, then whenever the light changes, and an empty list at midnight. Uphill asks for a new one whenever something changes.
    func getTimeline(in context: Context, completion: @escaping (Timeline<Entry>) -> Void) {
        let file = TaskFile.load()
        let midnight = Calendar.current.nextDate(after: .now, matching: DateComponents(hour: 0, minute: 0, second: 0), matchingPolicy: .nextTime)!
        var entries = [Entry(date: .now, file: file)]
        for minute in stride(from: (Entry.minute(.now) / 15 + 1) * 15, to: 1440, by: 15) where file.colors(at: minute) != file.colors(at: minute - 15) {
            if let at = Calendar.current.date(bySettingHour: minute / 60, minute: minute % 60, second: 0, of: .now) { entries.append(Entry(date: at, file: file)) }
        }
        entries.append(Entry(date: midnight, file: file))
        completion(Timeline(entries: entries, policy: .after(midnight.addingTimeInterval(60))))
    }
}

/// The widget's colours, mixed the same way as on Android.
struct Palette {
    let background, text, muted, circle: Color

    /// Background, text and circles, as RRGGBB.
    init(_ rgb: [Int]) {
        func channels(_ c: Int) -> [Double] { [16, 8, 0].map { Double((c >> $0) & 0xFF) / 255 } }
        func color(_ c: [Double]) -> Color { Color(.sRGB, red: c[0], green: c[1], blue: c[2]) }
        let solid = channels(rgb[0]), ink = channels(rgb[1])
        background = color(solid)
        text = color(ink)
        muted = color(zip(solid, ink).map { $0 + ($1 - $0) * 0.62 })
        circle = color(channels(rgb[2]))
    }
}

struct TasksView: View {
    let entry: Entry
    @Environment(\.widgetFamily) private var family

    private var small: Bool { family == .systemSmall }

    var body: some View {
        let colors = Palette(entry.colors)
        let total = entry.tasks.reduce(0) { $0 + $1.weight }
        let done = entry.tasks.reduce(0) { $0 + Double($1.weight) * $1.share }
        VStack(alignment: .leading, spacing: 0) {
            HStack {
                Text(family == .systemSmall ? "Today" : "Today's climb").foregroundStyle(colors.text)
                Spacer(minLength: 4)
                if total > 0 { Text("\(Int((100 * done / Double(total)).rounded()))%").foregroundStyle(colors.circle).widgetAccentable() }
                // A small widget can't hold links of its own; a click beside its tasks does the same.
                if family == .systemSmall { plus(colors) } else { Link(destination: TaskFile.link("add")) { plus(colors) } }
            }
            .font(.system(size: 16, weight: .bold))
            .padding(.bottom, 6)
            if entry.tasks.isEmpty {
                Text("No rocks yet. Click + to add one.").font(.system(size: 14)).foregroundStyle(colors.muted)
            }
            // Every task in full if there is room, or else as many as there is room for.
            if !entry.tasks.isEmpty {
                ViewThatFits(in: .vertical) {
                    ForEach((1...min(entry.tasks.count, 12)).reversed(), id: \.self) { list(entry.tasks, first: $0, colors).fixedSize(horizontal: false, vertical: true) }
                    list(entry.tasks, first: 1, colors)
                }
            }
            Spacer(minLength: 0)
        }
        .padding(16)
        .containerBackground(for: .widget) { colors.background }
        .widgetURL(TaskFile.link(family == .systemSmall || entry.tasks.isEmpty ? "add" : "open"))
    }

    private func list(_ tasks: [TaskFile.Task], first: Int, _ colors: Palette) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            ForEach(tasks.prefix(first)) { row($0, colors) }
            if first < tasks.count {
                Text("and \(tasks.count - first) more").font(.system(size: 13)).foregroundStyle(colors.muted).padding(.top, 6)
            }
        }
    }

    /// As in the app, what is left to do is as bold as it is heavy. The circle ticks, the text opens the task in Uphill. A small widget can't hold links, so there all of it ticks.
    private func row(_ task: TaskFile.Task, _ colors: Palette) -> some View {
        let state = "\(task.title), \(task.done ? "done" : "not done")"
        let circle = Image(systemName: task.done ? "checkmark.circle.fill" : "circle")
            .font(.system(size: 20))
            .foregroundStyle(colors.circle)
            .widgetAccentable(task.done)
            .frame(height: 31)
        let text = Text(task.title).font(.system(size: 14.5, weight: task.done || task.weight == 1 ? .regular : task.weight == 3 ? .bold : .medium))
            .foregroundStyle(task.done ? colors.muted : colors.text)
            .padding(.leading, 9).padding(.vertical, 5)
            .frame(maxWidth: .infinity, alignment: .leading)
            .contentShape(Rectangle())
        return HStack(spacing: 0) {
            if small {
                Button(intent: ToggleTask(task.id)) { HStack(spacing: 0) { circle; text } }.accessibilityLabel(state)
            } else {
                Button(intent: ToggleTask(task.id)) { circle.contentShape(Rectangle()) }.accessibilityLabel("Tick \(state)")
                Link(destination: TaskFile.link("edit/\(task.id)")) { text }.accessibilityLabel("Edit \(task.title)")
            }
        }
        .buttonStyle(.plain)
    }

    private func plus(_ colors: Palette) -> some View {
        Image(systemName: "plus").font(.system(size: 15, weight: .bold)).foregroundStyle(colors.circle)
            .frame(width: 26, height: 22).contentShape(Rectangle()).accessibilityLabel("Add a task")
    }
}
