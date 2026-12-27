import SwiftUI

extension View {
    /// Keeps the iOS 16 deployment target while using the iOS 17 `onChange`
    /// overload on newer systems, so Xcode does not warn about the deprecated
    /// `onChange(of:perform:)` form.
    @ViewBuilder
    func onChangeCompat<Value: Equatable>(
        of value: Value,
        perform action: @escaping (Value) -> Void
    ) -> some View {
        if #available(iOS 17.0, *) {
            onChange(of: value) { _, newValue in
                action(newValue)
            }
        } else {
            modifier(LegacyOnChangeModifier(value: value, action: action))
        }
    }
}

private struct LegacyOnChangeModifier<Value: Equatable>: ViewModifier {
    let value: Value
    let action: (Value) -> Void

    func body(content: Content) -> some View {
        content.onChange(of: value, perform: action)
    }
}
