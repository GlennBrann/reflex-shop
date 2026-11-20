import Foundation

/// Minimal blocking TCP client: stdin line → socket, socket line → stdout.
enum SocketClient {
    static func run(port: UInt16) -> Int32 {
        let fd = socket(AF_INET, SOCK_STREAM, 0)
        guard fd >= 0 else { return fail("socket() failed") }

        var address = sockaddr_in()
        address.sin_family = sa_family_t(AF_INET)
        address.sin_port = port.bigEndian
        address.sin_addr.s_addr = inet_addr("127.0.0.1")
        let connected = withUnsafePointer(to: &address) {
            $0.withMemoryRebound(to: sockaddr.self, capacity: 1) {
                connect(fd, $0, socklen_t(MemoryLayout<sockaddr_in>.size))
            }
        }
        guard connected == 0 else {
            return fail("Could not connect to 127.0.0.1:\(port). Is the app running in the simulator (Debug build)?")
        }
        defer { close(fd) }

        var pending = Data()
        while let line = readLine() {
            if line.trimmingCharacters(in: .whitespaces).isEmpty { continue }
            if line == "exit" || line == "quit" { break }
            let bytes = Array((line + "\n").utf8)
            guard write(fd, bytes, bytes.count) == bytes.count else { return fail("write failed") }

            // Read until we have a full response line.
            while !pending.contains(UInt8(ascii: "\n")) {
                var chunk = [UInt8](repeating: 0, count: 64 * 1024)
                let count = read(fd, &chunk, chunk.count)
                guard count > 0 else { return fail("connection closed by app") }
                pending.append(contentsOf: chunk[0..<count])
            }
            let newline = pending.firstIndex(of: UInt8(ascii: "\n"))!
            print(String(decoding: pending[pending.startIndex..<newline], as: UTF8.self))
            fflush(stdout)
            pending = Data(pending[pending.index(after: newline)...])
        }
        return 0
    }

    private static func fail(_ message: String) -> Int32 {
        FileHandle.standardError.write(Data("reflex: \(message)\n".utf8))
        return 1
    }
}
