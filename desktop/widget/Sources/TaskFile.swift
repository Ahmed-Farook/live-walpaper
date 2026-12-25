import Foundation

/// The app's own saved tasks. The widget runs in a process of its own, even while Uphill is closed, so
/// it reads this file directly and, when it has to, changes it.
struct TaskFile {
    struct Task: Identifiable, Hashable {
        let id: Int
        let title: String
        let weight: Int
        let done: Bool
        /// How much of it is behind the climber, as in the app's Task.share.
        var share: Double = 0
    }

    static let folder: URL = {
        // A sandboxed process is told its private folder is home; the user's real one is wanted here.
        let home = String(cString: getpwuid(getuid()).pointee.pw_dir)
        let name = Bundle.main.object(forInfoDictionaryKey: "UphillFolder") as? String ?? "Uphill"
        return URL(fileURLWithPath: home).appendingPathComponent("Library/Application Support/\(name)", isDirectory: true)
    }()
    private static var file: URL { folder.appendingPathComponent("uphill.json") }

    private(set) var json: [String: Any]

    static func load() -> TaskFile {
        for name in ["uphill.json", "uphill.json.bak"] {
            if let data = try? Data(contentsOf: folder.appendingPathComponent(name)),
               let json = try? JSONSerialization.jsonObject(with: data) as? [String: Any] { return TaskFile(json: json) }
        }
        return TaskFile(json: [:])
    }

    /// ISO yyyy-MM-dd, as the app writes it, whatever calendar the Mac is set to.
    static func day(_ date: Date) -> String {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = .current
        let c = calendar.dateComponents([.year, .month, .day], from: date)
        return String(format: "%04d-%02d-%02d", c.year!, c.month!, c.day!)
    }

    private var raw: [[String: Any]] { json["tasks"] as? [[String: Any]] ?? [] }

    func tasks(on date: Date) -> [Task] {
        let day = Self.day(date)
        // The user's own order, or else that of creation, as in the app's Task.place.
        let place = { (t: [String: Any]) in t["rank"] as? Int ?? t["id"] as? Int ?? 0 }
        return raw.sorted { (place($0), $0["id"] as? Int ?? 0) < (place($1), $1["id"] as? Int ?? 0) }.compactMap {
            guard $0["date"] as? String == day, let id = $0["id"] as? Int, let title = $0["title"] as? String else { return nil }
            let done = $0["done"] as? Bool ?? false, steps = $0["steps"] as? [[String: Any]] ?? []
            let share = done ? 1 : steps.isEmpty ? 0 : 0.9 * Double(steps.filter { $0["done"] as? Bool == true }.count) / Double(steps.count)
            return Task(id: id, title: title, weight: $0["weight"] as? Int ?? 2, done: done, share: share)
        }
    }

    /// As every list shows them: what is left to do first, then what is done.
    func list(on date: Date) -> [Task] {
        let all = tasks(on: date)
        return all.filter { !$0.done } + all.filter(\.done)
    }

    private var settings: [String: Any] { json["settings"] as? [String: Any] ?? [:] }
    /// Background, text and circles at a minute of the day. The app works them out for every quarter of an
    /// hour; older versions of it, for every hour.
    func colors(at minute: Int) -> [Int] {
        let parts = settings["widgetHours"] as? [[Int]] ?? [], i = minute * parts.count / 1440
        return parts.indices.contains(i) && parts[i].count == 3 ? parts[i] : [0x140C07, 0xF7EEE1, 0xF2A33A]
    }

    /// uphill://add, uphill://edit/<task> and uphill://open, answered by the app.
    static func link(_ action: String) -> URL { URL(string: "\(folder.lastPathComponent.lowercased())://\(action)")! }

    // MARK: Ticking

    static func toggle(_ id: Int) async {
        let wanted = !(load().tasks(on: .now).first { $0.id == id }?.done ?? true)
        if !toggleWhileClosed(id) {
            // Uphill is open and holds the tasks in memory: ask it, then wait for the change to be saved.
            let requests = folder.appendingPathComponent("widget-requests", isDirectory: true)
            try? FileManager.default.createDirectory(at: requests, withIntermediateDirectories: true)
            try? Data().write(to: requests.appendingPathComponent("\(id)-\(UUID().uuidString)"))
            for _ in 0..<30 where load().tasks(on: .now).first(where: { $0.id == id })?.done != wanted {
                try? await _Concurrency.Task.sleep(for: .milliseconds(100))
            }
        }
    }

    /// Changes the file itself, if Uphill isn't running. The app holds this lock for as long as it is.
    private static func toggleWhileClosed(_ id: Int) -> Bool {
        let descriptor = open(folder.appendingPathComponent("lock").path, O_RDWR | O_CREAT, 0o644)
        guard descriptor >= 0 else { return false }
        defer { close(descriptor) }
        var lock = flock(l_start: 0, l_len: 0, l_pid: 0, l_type: Int16(F_WRLCK), l_whence: Int16(SEEK_SET))
        guard fcntl(descriptor, F_SETLK, &lock) == 0 else { return false }

        var saved = load()
        saved.flip(id, today: day(.now))
        if let data = try? JSONSerialization.data(withJSONObject: saved.json) { try? data.write(to: file, options: .atomic) }
        return true
    }

    /// The same rules as TaskStore.toggle: it ends a focus session on the task, and a day with every
    /// task done is a summit.
    private mutating func flip(_ id: Int, today: String) {
        var tasks = raw
        guard let i = tasks.firstIndex(where: { $0["id"] as? Int == id }) else { return }
        tasks[i]["done"] = !(tasks[i]["done"] as? Bool ?? false)
        // The user's other devices go by this.
        tasks[i]["tickedAt"] = max(Int(Date.now.timeIntervalSince1970 * 1000), (tasks[i]["tickedAt"] as? Int ?? 0) + 1)
        json["tasks"] = tasks
        if let focus = json["focus"] as? [String: Any], focus["taskId"] as? Int == id { json["focus"] = nil }
        var summits = Set(json["summits"] as? [String] ?? [])
        let todays = tasks.filter { $0["date"] as? String == today }
        if !todays.isEmpty && todays.allSatisfy({ $0["done"] as? Bool == true }) { summits.insert(today) } else { summits.remove(today) }
        json["summits"] = summits.sorted()
    }
}
