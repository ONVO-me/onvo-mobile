import Darwin
import Foundation
import QuartzCore
import UIKit

/// Opt-in lightweight iOS resource & frame telemetry probe for controlled apples-to-apples
/// Swift vs. KMP benchmarking. Completely inactive unless `ONVO_PERF_TELEMETRY=1` or
/// `--perf-telemetry` is passed at launch.
///
/// Captures real Darwin Mach kernel + CADisplayLink metrics every 1.0s:
/// - Actual `CADisplayLink` frame-present intervals (ms)
/// - Main-thread `CFRunLoopObserver` active work durations (ms), separating main-thread
///   build/draw cost from `x86sim` software rasterizer ceiling
/// - Mach `TASK_VM_INFO`: `phys_footprint` (Apple Jetsam/Instruments metric), `resident_size`,
///   `resident_size_peak`, `internal`, `compressed`
/// - Mach `MACH_TASK_BASIC_INFO` + `task_threads` + `THREAD_BASIC_INFO`: exact CPU time (ms),
///   interval CPU%, and active OS Mach thread count
/// - Disk cache footprint under `Library/Caches` + open FD & socket counts
final class PerfTelemetryProbe: NSObject, @unchecked Sendable {
    static let shared = PerfTelemetryProbe()

    private let lock = NSLock()
    private let sampleQueue = DispatchQueue(label: "me.onvo.perf.telemetry", qos: .utility)
    private var started = false
    private var startUptime = CACurrentMediaTime()

    // DisplayLink & RunLoop main-thread timing buffers (guarded by `lock`)
    private var displayLink: CADisplayLink?
    private var lastLinkTimestamp: CFTimeInterval = 0
    private var frameIntervalsMs: [Double] = []
    private var mainWorkMs: [Double] = []
    private var runLoopWakeAt: CFTimeInterval = 0
    private var runLoopObserver: CFRunLoopObserver?

    // Sampling timer & CPU baseline (accessed on `sampleQueue`)
    private var timer: DispatchSourceTimer?
    private var prevCpuMs: Double = 0
    private var prevWallMs: Double = 0
    private var tickCount: Int = 0
    private var lastCacheKb: Int = 0
    private var lastCacheDirs: [String: Int] = [:]
    private var lastOpenFds: Int = 0
    private var lastOpenSockets: Int = 0
    private var fileHandle: FileHandle?

    static func startIfEnabled() {
        let env = ProcessInfo.processInfo.environment
        let args = ProcessInfo.processInfo.arguments
        guard env["ONVO_PERF_TELEMETRY"] == "1" || args.contains("--perf-telemetry") else { return }
        shared.start()
    }

    private func start() {
        lock.lock()
        if started {
            lock.unlock()
            return
        }
        started = true
        startUptime = CACurrentMediaTime()
        lock.unlock()

        let outPath = (NSTemporaryDirectory() as NSString).appendingPathComponent("onvo_perf_telemetry.jsonl")
        FileManager.default.createFile(atPath: outPath, contents: nil)
        fileHandle = FileHandle(forWritingAtPath: outPath)
        fileHandle?.truncateFile(atOffset: 0)

        DispatchQueue.main.async { [weak self] in
            self?.installMainThreadHooks()
        }

        let (cpuMs, _) = Self.readCpuAndThreads()
        prevCpuMs = cpuMs
        prevWallMs = Date().timeIntervalSince1970 * 1000.0

        let src = DispatchSource.makeTimerSource(queue: sampleQueue)
        src.schedule(deadline: .now() + 1.0, repeating: 1.0)
        src.setEventHandler { [weak self] in
            self?.emitSample()
        }
        timer = src
        src.resume()
    }

    private func installMainThreadHooks() {
        let link = CADisplayLink(target: self, selector: #selector(onDisplayLink(_:)))
        link.add(to: .main, forMode: .common)
        displayLink = link

        let activities: CFRunLoopActivity = [.afterWaiting, .beforeWaiting]
        let ctx = Unmanaged.passUnretained(self).toOpaque()
        var context = CFRunLoopObserverContext(
            version: 0,
            info: ctx,
            retain: nil,
            release: nil,
            copyDescription: nil
        )
        let observer = CFRunLoopObserverCreate(
            kCFAllocatorDefault,
            activities.rawValue,
            true,
            0,
            { _, activity, info in
                guard let info else { return }
                let probe = Unmanaged<PerfTelemetryProbe>.fromOpaque(info).takeUnretainedValue()
                let now = CACurrentMediaTime()
                if activity.contains(.afterWaiting) {
                    probe.runLoopWakeAt = now
                } else if activity.contains(.beforeWaiting), probe.runLoopWakeAt > 0 {
                    let durMs = (now - probe.runLoopWakeAt) * 1000.0
                    probe.runLoopWakeAt = 0
                    if durMs >= 0.05 && durMs < 10_000.0 {
                        probe.lock.lock()
                        probe.mainWorkMs.append((durMs * 10.0).rounded() / 10.0)
                        probe.lock.unlock()
                    }
                }
            },
            &context
        )
        if let observer {
            CFRunLoopAddObserver(CFRunLoopGetMain(), observer, .commonModes)
            runLoopObserver = observer
        }
    }

    @objc private func onDisplayLink(_ link: CADisplayLink) {
        let ts = link.timestamp
        if lastLinkTimestamp > 0 {
            let dtMs = (ts - lastLinkTimestamp) * 1000.0
            if dtMs > 0.5 && dtMs < 10_000.0 {
                let rounded = (dtMs * 10.0).rounded() / 10.0
                lock.lock()
                frameIntervalsMs.append(rounded)
                lock.unlock()
            }
        }
        lastLinkTimestamp = ts
    }

    private func emitSample() {
        tickCount += 1
        let nowWallMs = Date().timeIntervalSince1970 * 1000.0
        let uptimeMs = (CACurrentMediaTime() - startUptime) * 1000.0

        lock.lock()
        let frames = frameIntervalsMs
        let mainWork = mainWorkMs
        frameIntervalsMs = []
        mainWorkMs = []
        lock.unlock()

        let vm = Self.readVmInfo()
        let (cpuMs, threads) = Self.readCpuAndThreads()
        let dtWall = max(1.0, nowWallMs - prevWallMs)
        let dtCpu = max(0.0, cpuMs - prevCpuMs)
        let cpuPct = (dtCpu / dtWall) * 100.0
        prevCpuMs = cpuMs
        prevWallMs = nowWallMs

        if tickCount == 1 || tickCount % 5 == 0 {
            let (totalKb, dirs) = Self.readDiskCaches()
            lastCacheKb = totalKb
            lastCacheDirs = dirs
            let (fds, socks) = Self.readFdCounts()
            lastOpenFds = fds
            lastOpenSockets = socks
        }

        let payload: [String: Any] = [
            "ts_ms": Int64(nowWallMs),
            "uptime_ms": Int64(uptimeMs),
            "phys_mb": Self.r2(vm.physMb),
            "rss_mb": Self.r2(vm.rssMb),
            "rss_peak_mb": Self.r2(vm.rssPeakMb),
            "internal_mb": Self.r2(vm.internalMb),
            "compressed_mb": Self.r2(vm.compressedMb),
            "cpu_pct": Self.r2(cpuPct),
            "cum_cpu_ms": Self.r1(cpuMs),
            "threads": threads,
            "open_fds": lastOpenFds,
            "open_sockets": lastOpenSockets,
            "cache_kb": lastCacheKb,
            "cache_dirs": lastCacheDirs,
            "frames_ms": frames,
            "main_ms": mainWork,
        ]

        guard let data = try? JSONSerialization.data(withJSONObject: payload, options: []),
              let json = String(data: data, encoding: .utf8) else { return }

        if let lineData = (json + "\n").data(using: .utf8) {
            fileHandle?.write(lineData)
        }
        // Also emit compact summary without raw frame arrays to oslog as secondary channel
        let compact = String(format: "[ONVO_PERF_TICK] ts=%lld phys=%.2f rss=%.2f cpu=%.1f thr=%d f=%d sock=%d cache_kb=%d",
                             Int64(nowWallMs), vm.physMb, vm.rssMb, cpuPct, threads, frames.count, lastOpenSockets, lastCacheKb)
        NSLog("%@", compact)
    }

    private struct VmSnapshot {
        let physMb: Double
        let rssMb: Double
        let rssPeakMb: Double
        let internalMb: Double
        let compressedMb: Double
    }

    private static func readVmInfo() -> VmSnapshot {
        var info = task_vm_info_data_t()
        var count = mach_msg_type_number_t(MemoryLayout<task_vm_info_data_t>.stride / MemoryLayout<integer_t>.stride)
        let kr = withUnsafeMutablePointer(to: &info) { ptr in
            ptr.withMemoryRebound(to: integer_t.self, capacity: Int(count)) {
                task_info(mach_task_self_, task_flavor_t(TASK_VM_INFO), $0, &count)
            }
        }
        guard kr == KERN_SUCCESS else {
            return VmSnapshot(physMb: 0, rssMb: 0, rssPeakMb: 0, internalMb: 0, compressedMb: 0)
        }
        let mb = 1048576.0
        return VmSnapshot(
            physMb: Double(info.phys_footprint) / mb,
            rssMb: Double(info.resident_size) / mb,
            rssPeakMb: Double(info.resident_size_peak) / mb,
            internalMb: Double(info.internal) / mb,
            compressedMb: Double(info.compressed) / mb
        )
    }

    private static func readCpuAndThreads() -> (Double, Int) {
        var totalMs: Double = 0
        var taskBasic = mach_task_basic_info_data_t()
        var taskCount = mach_msg_type_number_t(MemoryLayout<mach_task_basic_info_data_t>.stride / MemoryLayout<integer_t>.stride)
        let tkr = withUnsafeMutablePointer(to: &taskBasic) { ptr in
            ptr.withMemoryRebound(to: integer_t.self, capacity: Int(taskCount)) {
                task_info(mach_task_self_, task_flavor_t(MACH_TASK_BASIC_INFO), $0, &taskCount)
            }
        }
        if tkr == KERN_SUCCESS {
            totalMs += Double(taskBasic.user_time.seconds) * 1000.0 + Double(taskBasic.user_time.microseconds) / 1000.0
            totalMs += Double(taskBasic.system_time.seconds) * 1000.0 + Double(taskBasic.system_time.microseconds) / 1000.0
        }

        var threadList: thread_act_array_t?
        var threadCount: mach_msg_type_number_t = 0
        let kr = task_threads(mach_task_self_, &threadList, &threadCount)
        guard kr == KERN_SUCCESS, let list = threadList else {
            return (totalMs, 0)
        }
        defer {
            let size = vm_size_t(Int(threadCount) * MemoryLayout<thread_act_t>.stride)
            vm_deallocate(mach_task_self_, vm_address_t(bitPattern: list), size)
        }
        for i in 0..<Int(threadCount) {
            var tinfo = thread_basic_info_data_t()
            var tinfoCount = mach_msg_type_number_t(MemoryLayout<thread_basic_info_data_t>.stride / MemoryLayout<integer_t>.stride)
            let r = withUnsafeMutablePointer(to: &tinfo) { ptr in
                ptr.withMemoryRebound(to: integer_t.self, capacity: Int(tinfoCount)) {
                    thread_info(list[i], thread_flavor_t(THREAD_BASIC_INFO), $0, &tinfoCount)
                }
            }
            if r == KERN_SUCCESS && (tinfo.flags & TH_FLAGS_IDLE) == 0 {
                totalMs += Double(tinfo.user_time.seconds) * 1000.0 + Double(tinfo.user_time.microseconds) / 1000.0
                totalMs += Double(tinfo.system_time.seconds) * 1000.0 + Double(tinfo.system_time.microseconds) / 1000.0
            }
        }
        return (totalMs, Int(threadCount))
    }

    private static func readDiskCaches() -> (Int, [String: Int]) {
        guard let cachesDir = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask).first else {
            return (0, [:])
        }
        let fm = FileManager.default
        var totalBytes: Int64 = 0
        var byTopDir: [String: Int64] = [:]
        guard let items = try? fm.contentsOfDirectory(at: cachesDir, includingPropertiesForKeys: [.isDirectoryKey, .fileSizeKey]) else {
            return (0, [:])
        }
        for item in items {
            let name = item.lastPathComponent
            var dirBytes: Int64 = 0
            if let en = fm.enumerator(at: item, includingPropertiesForKeys: [.fileSizeKey, .isRegularFileKey]) {
                for case let f as URL in en {
                    if let vals = try? f.resourceValues(forKeys: [.fileSizeKey, .isRegularFileKey]),
                       vals.isRegularFile == true {
                        dirBytes += Int64(vals.fileSize ?? 0)
                    }
                }
            } else if let vals = try? item.resourceValues(forKeys: [.fileSizeKey]) {
                dirBytes = Int64(vals.fileSize ?? 0)
            }
            totalBytes += dirBytes
            if dirBytes >= 1024 {
                byTopDir[name] = dirBytes
            }
        }
        let topKb = byTopDir.mapValues { Int($0 / 1024) }
        return (Int(totalBytes / 1024), topKb)
    }

    private static func readFdCounts() -> (Int, Int) {
        var openFds = 0
        var sockets = 0
        var st = stat()
        for fd: Int32 in 0..<512 {
            if fstat(fd, &st) == 0 {
                openFds += 1
                if (st.st_mode & S_IFMT) == S_IFSOCK {
                    sockets += 1
                }
            }
        }
        return (openFds, sockets)
    }

    private static func r1(_ v: Double) -> Double { (v * 10.0).rounded() / 10.0 }
    private static func r2(_ v: Double) -> Double { (v * 100.0).rounded() / 100.0 }
}
