import SwiftUI

enum Brand {
    static let canvas = Color(red: 14 / 255, green: 12 / 255, blue: 21 / 255)
    static let card = Color(red: 25 / 255, green: 22 / 255, blue: 37 / 255)
    static let surface = Color(red: 36 / 255, green: 32 / 255, blue: 52 / 255)
    static let text = Color(red: 250 / 255, green: 246 / 255, blue: 240 / 255)
    static let muted = Color(red: 179 / 255, green: 171 / 255, blue: 196 / 255)
    static let crimson = Color(red: 230 / 255, green: 57 / 255, blue: 86 / 255)
    static let amber = Color(red: 244 / 255, green: 162 / 255, blue: 54 / 255)
    static let teal = Color(red: 46 / 255, green: 196 / 255, blue: 182 / 255)
    static let spotify = Color(red: 30 / 255, green: 215 / 255, blue: 96 / 255)
    static let border = Color(red: 255 / 255, green: 245 / 255, blue: 230 / 255).opacity(0.10)
    static let vinyl = Color(red: 18 / 255, green: 16 / 255, blue: 26 / 255)
}

enum Poppins {
    static func light(_ size: CGFloat) -> Font { .custom("Poppins-Light", size: size) }
    static func regular(_ size: CGFloat) -> Font { .custom("Poppins-Regular", size: size) }
    static func medium(_ size: CGFloat) -> Font { .custom("Poppins-Medium", size: size) }
    static func semibold(_ size: CGFloat) -> Font { .custom("Poppins-SemiBold", size: size) }
    static func bold(_ size: CGFloat) -> Font { .custom("Poppins-Bold", size: size) }
    static func extraBold(_ size: CGFloat) -> Font { .custom("Poppins-ExtraBold", size: size) }
}
