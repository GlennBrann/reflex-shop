import Foundation
import Network
import OSLog
import ReflexCore

/// A tiny localhost TCP server that exposes the Introspector of a *real, running* app.
/// It talks to the exact same ViewModels the screens are bound to.
///
/// The app only starts it inside `#if DEBUG`, so it never runs in release builds.
/// Protocol: newline-delimited commands in, one line of JSON out per command.
@MainActor
public final class DebugServer {
    nonisolated public static let defaultPort: UInt16 = 9876

    private let introspector: Introspector
    private var listener: NWListener?

    public init(introspector: Introspector) {
        self.introspector = introspector
    }

    public func start(port: UInt16 = DebugServer.defaultPort) throws {
        let parameters = NWParameters.tcp
        parameters.requiredLocalEndpoint = .hostPort(host: "127.0.0.1", port: NWEndpoint.Port(rawValue: port)!)
        parameters.allowLocalEndpointReuse = true

        let listener = try NWListener(using: parameters)
        listener.stateUpdateHandler = { state in
            switch state {
            case .ready:
                Log.introspection.notice("Debug server listening on 127.0.0.1:\(port, privacy: .public)")
            case .failed(let error):
                Log.introspection.error("Debug server failed: \(String(describing: error), privacy: .public)")
            default:
                break
            }
        }
        listener.newConnectionHandler = { [weak self] connection in
            Task { @MainActor in self?.accept(connection) }
        }
        listener.start(queue: .main)
        self.listener = listener
    }

    public func stop() {
        listener?.cancel()
        listener = nil
    }

    private func accept(_ connection: NWConnection) {
        Log.introspection.info("CLI connected")
        connection.start(queue: .main)
        receive(on: connection, buffer: Data())
    }

    private func receive(on connection: NWConnection, buffer: Data) {
        connection.receive(minimumIncompleteLength: 1, maximumLength: 64 * 1024) { [weak self] data, _, isComplete, error in
            Task { @MainActor in
                guard let self else { return }
                var buffer = buffer
                if let data { buffer.append(data) }

                while let newline = buffer.firstIndex(of: UInt8(ascii: "\n")) {
                    let line = String(decoding: buffer[buffer.startIndex..<newline], as: UTF8.self)
                    buffer = Data(buffer[buffer.index(after: newline)...])
                    let response = await self.introspector.handle(line)
                    connection.send(content: Data((response + "\n").utf8), completion: .contentProcessed { _ in })
                }

                if let error {
                    Log.introspection.error("CLI connection error: \(String(describing: error), privacy: .public)")
                    connection.cancel()
                } else if isComplete {
                    Log.introspection.info("CLI disconnected")
                    connection.cancel()
                } else {
                    self.receive(on: connection, buffer: buffer)
                }
            }
        }
    }
}
