import CoreBluetooth

/// Shows this Mac over Bluetooth for a moment, so that Android can link the phone with it. Nothing
/// connects to it: Android only needs to see it nearby.
@MainActor
final class Announcer: NSObject, CBPeripheralManagerDelegate {
    private var manager: CBPeripheralManager?
    private var waiting: [CheckedContinuation<CBManagerState, Never>] = []
    private var starting: CheckedContinuation<Bool, Never>?
    private var ending: Task<Void, Never>?

    /// Returns the problem for the phone, if there is one. The first time macOS asks the user.
    func announce(_ id: UUID?) async -> String? {
        ending?.cancel()
        manager?.stopAdvertising()
        guard let id else { return nil }
        switch await state() {
        case .poweredOn: break
        case .unauthorized: return "bluetooth_denied"
        case .poweredOff: return "bluetooth_off"
        default: return "bluetooth_missing"
        }
        let started = await withCheckedContinuation { answer in
            starting?.resume(returning: false)
            starting = answer
            manager?.startAdvertising([CBAdvertisementDataServiceUUIDsKey: [CBUUID(nsuuid: id)]])
        }
        guard started else { return "bluetooth_failed" }
        ending = Task { [weak self] in
            do { try await Task.sleep(for: .seconds(60)) } catch { return }
            self?.manager?.stopAdvertising()
        }
        return nil
    }

    /// It is unknown until macOS starts Bluetooth and the user answers.
    private func state() async -> CBManagerState {
        let manager = manager ?? CBPeripheralManager(delegate: self, queue: .main)
        self.manager = manager
        guard manager.state == .unknown || manager.state == .resetting else { return manager.state }
        return await withCheckedContinuation { waiting.append($0) }
    }

    nonisolated func peripheralManagerDidStartAdvertising(_ peripheral: CBPeripheralManager, error: (any Error)?) {
        let started = error == nil
        MainActor.assumeIsolated {
            starting?.resume(returning: started)
            starting = nil
        }
    }

    nonisolated func peripheralManagerDidUpdateState(_ peripheral: CBPeripheralManager) {
        let state = peripheral.state
        guard state != .unknown, state != .resetting else { return }
        MainActor.assumeIsolated {
            waiting.forEach { $0.resume(returning: state) }
            waiting = []
        }
    }
}
