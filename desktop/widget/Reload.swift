import WidgetKit

/// Called by the app, which has no other way to reach WidgetKit, each time the tasks have been saved.
@_cdecl("uphill_reload_widgets")
public func reloadWidgets() {
    WidgetCenter.shared.reloadAllTimelines()
}
