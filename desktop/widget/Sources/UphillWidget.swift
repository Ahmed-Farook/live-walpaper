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
        .description("Tick off today's tasks. Choose its color in Uphill's Settings.")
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
    var color = 0x140C07

    init(date: Date, file: TaskFile) {
        self.date = date
        tasks = file.tasks(on: date)
        color = file.color
    }

    init(sample: [TaskFile.Task]) {
        date = .now
        tasks = sample
    }

    static let sample = Entry(sample: [
        .init(id: 1, title: "Morning walk", weight: 2, done: true),
        .init(id: 2, title: "Write the report", weight: 2, done: false),
    ])
}

struct Provider: TimelineProvider {
    func placeholder(in context: Context) -> Entry { .sample }

    func getSnapshot(in context: Context, completion: @escaping (Entry) -> Void) {
        let now = Entry(date: .now, file: .load())
        completion(context.isPreview && now.tasks.isEmpty ? .sample : now)
    }

    /// Now, and an empty list at midnight. Uphill asks for a new one whenever something changes.
    func getTimeline(in context: Context, completion: @escaping (Timeline<Entry>) -> Void) {
        let file = TaskFile.load()
        let midnight = Calendar.current.nextDate(after: .now, matching: DateComponents(hour: 0, minute: 0, second: 0), matchingPolicy: .nextTime)!
        completion(Timeline(entries: [Entry(date: .now, file: file), Entry(date: midnight, file: file)], policy: .after(midnight.addingTimeInterval(60))))
    }
}

/// The widget's colours, all following from the background the user picked, as on Android.
struct Palette {
    let background, text, muted, accent: Color

    init(_ rgb: Int) {
        func channels(_ c: Int) -> [Double] { [16, 8, 0].map { Double((c >> $0) & 0xFF) / 255 } }
        func color(_ c: [Double]) -> Color { Color(.sRGB, red: c[0], green: c[1], blue: c[2]) }
        let solid = channels(rgb)
        let linear = solid.map { $0 <= 0.04045 ? $0 / 12.92 : pow(($0 + 0.055) / 1.055, 2.4) }
        let onDark = 0.2126 * linear[0] + 0.7152 * linear[1] + 0.0722 * linear[2] < 0.4
        let ink = channels(onDark ? 0xF7EEE1 : 0x17100B)
        background = color(solid)
        text = color(ink)
        muted = color(zip(solid, ink).map { $0 + ($1 - $0) * 0.62 })
        accent = color(channels(onDark ? 0xF2A33A : 0x9A5200))
    }
}

struct TasksView: View {
    let entry: Entry
    @Environment(\.widgetFamily) private var family

    private var rows: Int { family == .systemLarge ? 9 : 3 }

    var body: some View {
        let colors = Palette(entry.color)
        let total = entry.tasks.reduce(0) { $0 + $1.weight }
        let done = entry.tasks.filter(\.done).reduce(0) { $0 + $1.weight }
        // When they don't all fit, what is left to do matters more than what is done.
        let fits = entry.tasks.count <= rows
        let shown = fits ? entry.tasks : Array((entry.tasks.filter { !$0.done } + entry.tasks.filter(\.done)).prefix(rows - 1))
        VStack(alignment: .leading, spacing: 0) {
            HStack {
                Text(family == .systemSmall ? "Today" : "Today's climb").foregroundStyle(colors.text)
                Spacer(minLength: 4)
                if total > 0 { Text("\(Int((100 * Double(done) / Double(total)).rounded()))%").foregroundStyle(colors.accent).widgetAccentable() }
            }
            .font(.system(size: 16, weight: .bold))
            .padding(.bottom, 6)
            if entry.tasks.isEmpty {
                Text("No rocks yet. Click to pick today's.").font(.system(size: 14)).foregroundStyle(colors.muted)
            }
            ForEach(shown) { task in
                Button(intent: ToggleTask(task.id)) {
                    HStack(spacing: 9) {
                        Image(systemName: task.done ? "checkmark.circle.fill" : "circle")
                            .font(.system(size: 20))
                            .foregroundStyle(task.done ? colors.accent : colors.muted)
                            .widgetAccentable(task.done)
                        Text(task.title).font(.system(size: 14.5)).lineLimit(1)
                            .foregroundStyle(task.done ? colors.muted : colors.text)
                        Spacer(minLength: 0)
                    }
                    .frame(height: 31)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("\(task.title), \(task.done ? "done" : "not done")")
            }
            if !fits {
                Text("and \(entry.tasks.count - shown.count) more").font(.system(size: 13)).foregroundStyle(colors.muted).padding(.top, 6)
            }
            Spacer(minLength: 0)
        }
        .padding(16)
        .containerBackground(for: .widget) { colors.background }
    }
}
