import Foundation

// The server stores flags as SQLite 0/1 integers and returns them raw from list
// endpoints but as real booleans from detail endpoints; amounts can be ints,
// floats or null. These wrappers accept all of those, and a missing key, so one
// odd field never makes a whole response undecodable.

/// A flag sent as `true`/`false`, `0`/`1`, null or not at all (→ `false`).
@propertyWrapper
struct Flag: Codable, Hashable, Sendable {
    var wrappedValue: Bool
    init(wrappedValue: Bool) { self.wrappedValue = wrappedValue }

    init(from decoder: Decoder) throws {
        wrappedValue = LenientValue.bool(try decoder.singleValueContainer()) ?? false
    }
    func encode(to encoder: Encoder) throws {
        var c = encoder.singleValueContainer()
        try c.encode(wrappedValue)
    }
}

/// Like `Flag`, but keeps "not sent" apart from `false`.
@propertyWrapper
struct OptionalFlag: Codable, Hashable, Sendable {
    var wrappedValue: Bool?
    init(wrappedValue: Bool?) { self.wrappedValue = wrappedValue }

    init(from decoder: Decoder) throws {
        wrappedValue = LenientValue.bool(try decoder.singleValueContainer())
    }
    func encode(to encoder: Encoder) throws {
        var c = encoder.singleValueContainer()
        try c.encode(wrappedValue)
    }
}

/// An amount in rupees: int, float, numeric string, null or missing (→ `0`).
@propertyWrapper
struct Amount: Codable, Hashable, Sendable {
    var wrappedValue: Double
    init(wrappedValue: Double) { self.wrappedValue = wrappedValue }

    init(from decoder: Decoder) throws {
        wrappedValue = LenientValue.double(try decoder.singleValueContainer()) ?? 0
    }
    func encode(to encoder: Encoder) throws {
        var c = encoder.singleValueContainer()
        try c.encode(wrappedValue)
    }
}

/// Text that may arrive as a bare number (parsed bills: age, serial number…).
@propertyWrapper
struct LooseText: Codable, Hashable, Sendable {
    var wrappedValue: String?
    init(wrappedValue: String?) { self.wrappedValue = wrappedValue }

    init(from decoder: Decoder) throws {
        wrappedValue = LenientValue.string(try decoder.singleValueContainer())
    }
    func encode(to encoder: Encoder) throws {
        var c = encoder.singleValueContainer()
        try c.encode(wrappedValue)
    }
}

private enum LenientValue {
    static func bool(_ c: SingleValueDecodingContainer) -> Bool? {
        if c.decodeNil() { return nil }
        if let b = try? c.decode(Bool.self) { return b }
        if let n = try? c.decode(Double.self) { return n != 0 }
        if let s = try? c.decode(String.self) { return ["1", "true", "yes"].contains(s.lowercased()) }
        return nil
    }
    static func double(_ c: SingleValueDecodingContainer) -> Double? {
        if c.decodeNil() { return nil }
        if let n = try? c.decode(Double.self) { return n }
        if let s = try? c.decode(String.self) { return Double(s) }
        return nil
    }
    static func string(_ c: SingleValueDecodingContainer) -> String? {
        if c.decodeNil() { return nil }
        if let s = try? c.decode(String.self) { return s }
        if let i = try? c.decode(Int.self) { return String(i) }
        if let n = try? c.decode(Double.self) { return String(n) }
        return nil
    }
}

// Synthesised Codable calls these; without them a missing key would throw.
extension KeyedDecodingContainer {
    func decode(_ type: Flag.Type, forKey key: Key) throws -> Flag {
        try decodeIfPresent(type, forKey: key) ?? Flag(wrappedValue: false)
    }
    func decode(_ type: OptionalFlag.Type, forKey key: Key) throws -> OptionalFlag {
        try decodeIfPresent(type, forKey: key) ?? OptionalFlag(wrappedValue: nil)
    }
    func decode(_ type: Amount.Type, forKey key: Key) throws -> Amount {
        try decodeIfPresent(type, forKey: key) ?? Amount(wrappedValue: 0)
    }
    func decode(_ type: LooseText.Type, forKey key: Key) throws -> LooseText {
        try decodeIfPresent(type, forKey: key) ?? LooseText(wrappedValue: nil)
    }
}
