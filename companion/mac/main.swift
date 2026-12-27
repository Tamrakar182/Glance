import CryptoKit
import Foundation
import IOKit.ps
import Network
import Security

let serviceType = "_glance-battery._tcp"
let codeAlphabet = Array("ABCDEFGHJKLMNPQRSTUVWXYZ23456789")
let codeLength = 12
let requestLimit = 256
let connectionLimit = 16
let connectionSeconds = 5.0
let accessorySources: Int32 = 4
let accessoryLimit = 16

struct Battery: Codable {
    let name: String
    let percent: Int
    let charging: Bool
    let accessory: Bool
}

struct Reading: Codable {
    let batteries: [Battery]
}

func fail(_ message: String) -> Never {
    FileHandle.standardError.write(Data((message + "\n").utf8))
    exit(1)
}

func randomBytes(_ count: Int) -> [UInt8] {
    var bytes = [UInt8](repeating: 0, count: count)
    guard SecRandomCopyBytes(kSecRandomDefault, count, &bytes) == errSecSuccess else { fail("No random numbers available") }
    return bytes
}

func loadCode() throws -> String {
    let folder = FileManager.default.homeDirectoryForCurrentUser.appendingPathComponent("Library/Application Support/Glance Battery")
    let file = folder.appendingPathComponent("code")
    if let stored = storedCode(in: file) { return stored }
    let code = String(randomBytes(codeLength).map { codeAlphabet[Int($0) % codeAlphabet.count] })
    try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true, attributes: [.posixPermissions: 0o700])
    let draft = folder.appendingPathComponent("code.\(getpid())")
    defer { unlink(draft.path) }
    guard FileManager.default.createFile(atPath: draft.path, contents: Data(code.utf8), attributes: [.posixPermissions: 0o600]) else {
        fail("The code couldn't be saved")
    }
    if link(draft.path, file.path) == 0 { return code }
    guard let stored = storedCode(in: file) else { fail("The code in \(file.path) can't be used. Delete that file to make a new one") }
    return stored
}

func storedCode(in file: URL) -> String? {
    guard let stored = try? String(contentsOf: file, encoding: .utf8), stored.count == codeLength else { return nil }
    return stored
}

func grouped(_ code: String) -> String {
    stride(from: 0, to: code.count, by: 4).map { String(code.dropFirst($0).prefix(4)) }.joined(separator: "-")
}

func readBatteries(name: String) -> [Battery] {
    let own = powerSources(in: IOPSCopyPowerSourcesInfo().takeRetainedValue())
        .filter { $0[kIOPSTypeKey] as? String == kIOPSInternalBatteryType }
        .compactMap { battery(from: $0, name: name, accessory: false) }
    return own + readAccessories()
}

func readAccessories() -> [Battery] {
    typealias CopySources = @convention(c) (Int32) -> Unmanaged<CFTypeRef>?
    guard let symbol = dlsym(dlopen(nil, RTLD_NOW), "IOPSCopyPowerSourcesByType"),
          let info = unsafeBitCast(symbol, to: CopySources.self)(accessorySources)?.takeRetainedValue()
    else { return [] }
    return powerSources(in: info)
        .filter { ($0[kIOPSTransportTypeKey] as? String)?.hasPrefix("Bluetooth") == true && $0[kIOPSIsPresentKey] as? Bool != false }
        .prefix(accessoryLimit)
        .compactMap { details in
            guard let name = details[kIOPSNameKey] as? String, !name.isEmpty else { return nil }
            let part = details["Part Identifier"] as? String ?? ""
            let isWhole = ["", "Single", "Combined"].contains(part)
            return battery(from: details, name: isWhole ? name : "\(name), \(part.lowercased())", accessory: true)
        }
}

func powerSources(in info: CFTypeRef) -> [[String: Any]] {
    (IOPSCopyPowerSourcesList(info).takeRetainedValue() as [CFTypeRef])
        .compactMap { IOPSGetPowerSourceDescription(info, $0)?.takeUnretainedValue() as? [String: Any] }
}

func battery(from details: [String: Any], name: String, accessory: Bool) -> Battery? {
    guard let current = details[kIOPSCurrentCapacityKey] as? Int, let most = details[kIOPSMaxCapacityKey] as? Int, most > 0 else { return nil }
    let percent = min(100, max(0, current * 100 / most))
    return Battery(name: name, percent: percent, charging: details[kIOPSIsChargingKey] as? Bool ?? false, accessory: accessory)
}

func reply(to line: String, key: SymmetricKey, name: String) -> Data? {
    let parts = line.split(separator: " ", omittingEmptySubsequences: false).map(String.init)
    guard parts.count == 3, parts[0] == "GLANCE1", parts[1].count == 32, let proof = bytes(hex: parts[2]),
          HMAC<SHA256>.isValidAuthenticationCode(proof, authenticating: Data("ask\n\(parts[1])".utf8), using: key),
          let json = try? JSONEncoder().encode(Reading(batteries: readBatteries(name: name)))
    else { return nil }
    let answer = Data("answer\n\(parts[1])\n".utf8) + json
    let signature = HMAC<SHA256>.authenticationCode(for: answer, using: key).map { String(format: "%02x", $0) }.joined()
    return json + Data("\n\(signature)\n".utf8)
}

func bytes(hex: String) -> Data? {
    let digits = Array(hex.utf8)
    guard digits.count == 64 else { return nil }
    var data = Data()
    for i in stride(from: 0, to: digits.count, by: 2) {
        guard let byte = UInt8(String(decoding: digits[i...i + 1], as: UTF8.self), radix: 16) else { return nil }
        data.append(byte)
    }
    return data
}

final class Server {
    private let key: SymmetricKey
    private let name: String
    private let listener: NWListener
    private var open: [ObjectIdentifier: NWConnection] = [:]

    init(code: String, name: String, port: NWEndpoint.Port) throws {
        key = SymmetricKey(data: Data(code.utf8))
        self.name = name
        listener = try NWListener(using: .tcp, on: port)
        listener.service = NWListener.Service(name: name, type: serviceType)
    }

    func start() {
        listener.stateUpdateHandler = { state in
            if case .failed(let error) = state { fail("Stopped listening: \(error)") }
        }
        listener.newConnectionHandler = { [weak self] in self?.accept($0) }
        listener.start(queue: .main)
    }

    private func accept(_ connection: NWConnection) {
        guard open.count < connectionLimit else { return connection.cancel() }
        let id = ObjectIdentifier(connection)
        open[id] = connection
        connection.stateUpdateHandler = { [weak self] state in
            switch state {
            case .failed: connection.cancel()
            case .cancelled: self?.open[id] = nil
            default: break
            }
        }
        connection.start(queue: .main)
        DispatchQueue.main.asyncAfter(deadline: .now() + connectionSeconds) { [weak connection] in connection?.cancel() }
        receive(connection, received: Data())
    }

    private func receive(_ connection: NWConnection, received: Data) {
        connection.receive(minimumIncompleteLength: 1, maximumLength: requestLimit) { [weak self] data, _, isComplete, error in
            guard let self else { return }
            let all = received + (data ?? Data())
            if let end = all.firstIndex(of: 10) {
                guard let answer = reply(to: String(decoding: all[..<end], as: UTF8.self), key: key, name: name) else { return connection.cancel() }
                connection.send(content: answer, contentContext: .finalMessage, isComplete: true, completion: .contentProcessed { _ in connection.cancel() })
            } else if isComplete || error != nil || all.count >= requestLimit {
                connection.cancel()
            } else {
                receive(connection, received: all)
            }
        }
    }
}

do {
    let code = try loadCode()
    if CommandLine.arguments.contains("--code") {
        print(grouped(code))
        exit(0)
    }
    let server = try Server(code: code, name: Host.current().localizedName ?? "Mac", port: 45654)
    server.start()
    withExtendedLifetime(server) { dispatchMain() }
} catch {
    fail("Couldn't start: \(error)")
}
