import Foundation
import CoreBluetooth

/// A fresh instance per attempt. All delegates and app events run on the
/// main queue. Only the selected role creates Bluetooth managers.
final class BluetoothLink: NSObject {
    enum Role { case check, presence, host, join }
    enum Event {
        case checked, listening, seen, onAir, hosting, searching, connecting, connected
        case packet(Data)
        case failure(String)
    }
    private let role: Role
    private let local: CBUUID?
    private let remote: CBUUID?
    private let writeID = CBUUID(string: LinkWire.write)
    private let notifyID = CBUUID(string: LinkWire.notify)
    private let clock: () -> Int
    private var event: ((Event) -> Void)?
    private var scanner: CBCentralManager?
    private var advertiser: CBPeripheralManager?
    private var service: CBMutableService?
    private var update: CBMutableCharacteristic?
    private var subscriber: CBCentral?
    private var device: CBPeripheral?
    private var writer: CBCharacteristic?
    private var notifications: CBCharacteristic?
    private var started = false, active = false, linked = false
    private var waitingForAd = false, writing = false
    private var incoming = FrameReader()
    private var outgoing: [Data] = []
    private var serial: UInt8 = 0
    private var valueLimit = 20
    private var transferDeadline = 0
    var canSend: Bool { active && linked && outgoing.isEmpty && !writing }

    init(role: Role, local: UUID? = nil, remote: UUID? = nil, clock: @escaping () -> Int,
         event: @escaping (Event) -> Void) {
        self.role = role
        self.local = local.map { CBUUID(string: $0.uuidString) }
        self.remote = remote.map { CBUUID(string: $0.uuidString) }
        self.clock = clock
        self.event = event
        super.init()
    }

    func start() {
        guard !active, event != nil else { return }
        active = true
        if role != .host {
            scanner = CBCentralManager(delegate: self, queue: .main,
                                       options: [CBCentralManagerOptionShowPowerAlertKey: false])
        }
        if role == .host || role == .presence {
            advertiser = CBPeripheralManager(delegate: self, queue: .main,
                                             options: [CBPeripheralManagerOptionShowPowerAlertKey: false])
        }
    }

    func close() {
        active = false
        event = nil
        device?.delegate = nil
        scanner?.delegate = nil
        advertiser?.delegate = nil
        if let manager = scanner, manager.state == .poweredOn {
            if manager.isScanning { manager.stopScan() }
            if let device { manager.cancelPeripheralConnection(device) }
        }
        if let manager = advertiser, manager.state == .poweredOn {
            manager.stopAdvertising()
            if role == .host { manager.removeAllServices() }
        }
        linked = false
        incoming = FrameReader()
        outgoing.removeAll()
        writing = false
        subscriber = nil
        device = nil
        writer = nil
        notifications = nil
        update = nil
        service = nil
        scanner = nil
        advertiser = nil
    }

    private func fail(_ message: String) {
        guard active else { return }
        let handler = event
        close()
        handler?(.failure(message))
    }

    private func changed(_ state: CBManagerState) {
        guard active else { return }
        switch state {
        case .unknown:
            if started { fail("Bluetooth became unavailable. Start again.") }
            return
        case .resetting: fail("Bluetooth is restarting. Try again shortly."); return
        case .poweredOff: fail("Turn Bluetooth on in Settings, then try again."); return
        case .unauthorized: fail("Allow Roomtone under Settings › Privacy & Security › Bluetooth."); return
        case .unsupported: fail("This device has no usable Bluetooth LE radio."); return
        case .poweredOn: break
        @unknown default: fail("Bluetooth is unavailable."); return
        }
        guard !started else { return }
        if role != .host && scanner?.state != .poweredOn { return }
        if (role == .host || role == .presence) && advertiser?.state != .poweredOn { return }
        started = true
        switch role {
        case .check:
            event?(.checked)
        case .join, .presence:
            guard let remote, let scanner else { fail("Missing the other phone’s signal."); return }
            scanner.scanForPeripherals(withServices: [remote],
                options: [CBCentralManagerScanOptionAllowDuplicatesKey: role == .presence])
            event?(role == .presence ? .listening : .searching)
        case .host:
            guard let local, let advertiser else { fail("Missing this room’s identifier."); return }
            let service = CBMutableService(type: local, primary: true)
            let input = CBMutableCharacteristic(type: writeID, properties: [.write],
                                                value: nil, permissions: [.writeable])
            let output = CBMutableCharacteristic(type: notifyID, properties: [.notify],
                                                 value: nil, permissions: [])
            service.characteristics = [input, output]
            self.service = service
            update = output
            advertiser.add(service)
        }
    }

    func announce() {
        guard active, started, !waitingForAd, let local, let advertiser,
              advertiser.state == .poweredOn, !advertiser.isAdvertising else {
            fail("Bluetooth could not start this signal. Please start a new trial.")
            return
        }
        waitingForAd = true
        advertiser.startAdvertising([CBAdvertisementDataServiceUUIDsKey: [local]])
    }

    func quiet() {
        if active, role == .presence, advertiser?.state == .poweredOn { advertiser?.stopAdvertising() }
    }

    func send(_ data: Data) {
        guard canSend else { return }
        outgoing = LinkWire.fragments(data, id: serial, valueLimit: valueLimit)
        serial &+= 1
        transferDeadline = clock() + 4_000
        pump()
    }

    func checkProgress() {
        if active && (!outgoing.isEmpty || writing) && clock() >= transferDeadline {
            fail("Bluetooth stopped responding. The session has been cleared.")
        }
    }

    private func pump() {
        guard active, linked, !outgoing.isEmpty else { return }
        if role == .host, let advertiser, let subscriber, let update {
            while let chunk = outgoing.first {
                // A false result means queue full. Retry this exact fragment
                // only after peripheralManagerIsReady(toUpdateSubscribers:).
                guard advertiser.updateValue(chunk, for: update, onSubscribedCentrals: [subscriber])
                else { return }
                outgoing.removeFirst()
            }
        } else if role == .join, !writing, let device, let writer {
            writing = true
            device.writeValue(outgoing.removeFirst(), for: writer, type: .withResponse)
        }
    }

    private func receive(_ chunk: Data) {
        if active, linked, let packet = incoming.receive(chunk, at: clock()) { event?(.packet(packet)) }
    }
}

extension BluetoothLink: CBCentralManagerDelegate {
    func centralManagerDidUpdateState(_ central: CBCentralManager) { changed(central.state) }

    func centralManager(_ central: CBCentralManager, didDiscover peripheral: CBPeripheral,
                        advertisementData: [String: Any], rssi RSSI: NSNumber) {
        guard active, started, let remote else { return }
        // iOS can move an advertised service into overflow when several apps
        // share the radio. Require an explicit match in either advertised list.
        let ordinary = advertisementData[CBAdvertisementDataServiceUUIDsKey] as? [CBUUID] ?? []
        let overflow = advertisementData[CBAdvertisementDataOverflowServiceUUIDsKey] as? [CBUUID] ?? []
        guard ordinary.contains(remote) || overflow.contains(remote) else { return }
        if role == .presence {
            // Timestamps are callback times. Core Bluetooth may coalesce reports.
            event?(.seen)
        } else if role == .join && device == nil {
            central.stopScan()
            device = peripheral
            peripheral.delegate = self
            central.connect(peripheral, options: nil)
            event?(.connecting)
        }
    }

    func centralManager(_ central: CBCentralManager, didConnect peripheral: CBPeripheral) {
        guard active, peripheral === device, let remote else { return }
        peripheral.discoverServices([remote])
    }

    func centralManager(_ central: CBCentralManager, didFailToConnect peripheral: CBPeripheral, error: Error?) {
        if peripheral === device { fail("The nearby link did not open. Bring both phones closer and retry.") }
    }

    func centralManager(_ central: CBCentralManager, didDisconnectPeripheral peripheral: CBPeripheral, error: Error?) {
        if peripheral === device { fail("The other phone disconnected. Session cleared.") }
    }
}

extension BluetoothLink: CBPeripheralDelegate {
    func peripheral(_ peripheral: CBPeripheral, didDiscoverServices error: Error?) {
        guard active, peripheral === device else { return }
        guard error == nil, let service = peripheral.services?.first(where: { $0.uuid == remote })
        else { fail("Room service unavailable. Check both names and the room code."); return }
        peripheral.discoverCharacteristics([writeID, notifyID], for: service)
    }

    func peripheral(_ peripheral: CBPeripheral, didDiscoverCharacteristicsFor service: CBService, error: Error?) {
        guard active, peripheral === device, service.uuid == remote else { return }
        guard error == nil, let entries = service.characteristics,
              let input = entries.first(where: { $0.uuid == writeID && $0.properties.contains(.write) }),
              let output = entries.first(where: { $0.uuid == notifyID && $0.properties.contains(.notify) }),
              peripheral.maximumWriteValueLength(for: .withResponse) >= 20
        else { fail("The other phone doesn’t offer a compatible notes link."); return }
        // The with-response limit may include queued long writes. Also use
        // the smaller unqueued limit, while still requiring write responses.
        valueLimit = max(20, min(peripheral.maximumWriteValueLength(for: .withoutResponse),
                                 peripheral.maximumWriteValueLength(for: .withResponse)))
        writer = input
        notifications = output
        peripheral.setNotifyValue(true, for: output)
    }

    func peripheral(_ peripheral: CBPeripheral, didUpdateNotificationStateFor characteristic: CBCharacteristic,
                    error: Error?) {
        guard active, peripheral === device, characteristic === notifications else { return }
        guard error == nil, characteristic.isNotifying else { fail("The notes link closed."); return }
        if !linked { linked = true; event?(.connected) }
    }

    func peripheral(_ peripheral: CBPeripheral, didUpdateValueFor characteristic: CBCharacteristic, error: Error?) {
        guard active, peripheral === device, characteristic === notifications else { return }
        guard error == nil, let data = characteristic.value else { fail("Bluetooth transfer failed."); return }
        receive(data)
    }

    func peripheral(_ peripheral: CBPeripheral, didWriteValueFor characteristic: CBCharacteristic, error: Error?) {
        guard active, peripheral === device, characteristic === writer, writing else { return }
        guard error == nil else { fail("The other phone could not receive a packet."); return }
        writing = false
        pump()
    }

    func peripheral(_ peripheral: CBPeripheral, didModifyServices invalidatedServices: [CBService]) {
        if peripheral === device, invalidatedServices.contains(where: { $0.uuid == remote }) {
            fail("The other phone closed the room. Session cleared.")
        }
    }
}

extension BluetoothLink: CBPeripheralManagerDelegate {
    func peripheralManagerDidUpdateState(_ peripheral: CBPeripheralManager) { changed(peripheral.state) }

    func peripheralManager(_ peripheral: CBPeripheralManager, didAdd service: CBService, error: Error?) {
        guard active, role == .host, service.uuid == local else { return }
        if error != nil { fail("Couldn’t open this room. Start both phones again."); return }
        announce()
    }

    func peripheralManagerDidStartAdvertising(_ peripheral: CBPeripheralManager, error: Error?) {
        guard active, waitingForAd else { return }
        waitingForAd = false
        guard error == nil else { fail("Couldn’t announce over Bluetooth. Try again."); return }
        if role == .presence { event?(.onAir) }
        if role == .host && !linked { event?(.hosting) }
    }

    func peripheralManager(_ peripheral: CBPeripheralManager, central: CBCentral,
                           didSubscribeTo characteristic: CBCharacteristic) {
        guard active, role == .host, characteristic.uuid == notifyID, subscriber == nil else { return }
        guard central.maximumUpdateValueLength >= 20 else { fail("Incompatible Bluetooth link."); return }
        valueLimit = central.maximumUpdateValueLength
        subscriber = central
        peripheral.stopAdvertising()
        linked = true
        event?(.connected)
    }

    func peripheralManager(_ peripheral: CBPeripheralManager, central: CBCentral,
                           didUnsubscribeFrom characteristic: CBCharacteristic) {
        if characteristic.uuid == notifyID, central.identifier == subscriber?.identifier {
            fail("The other phone left. Session cleared.")
        }
    }

    func peripheralManager(_ peripheral: CBPeripheralManager, didReceiveRead request: CBATTRequest) {
        peripheral.respond(to: request, withResult: .readNotPermitted)
    }

    func peripheralManager(_ peripheral: CBPeripheralManager, didReceiveWrite requests: [CBATTRequest]) {
        guard let first = requests.first else { return }
        // Core Bluetooth requires one response for an entire group of writes.
        guard active, linked, let subscriber, requests.allSatisfy({
            $0.central.identifier == subscriber.identifier && $0.characteristic.uuid == writeID
        }) else {
            peripheral.respond(to: first, withResult: .writeNotPermitted)
            return
        }
        guard requests.allSatisfy({ $0.offset == 0 }) else {
            peripheral.respond(to: first, withResult: .invalidOffset)
            return
        }
        let values = requests.compactMap { $0.value }
        guard values.count == requests.count, values.allSatisfy({ (3...NoteKeys.maximum).contains($0.count) }) else {
            peripheral.respond(to: first, withResult: .invalidAttributeValueLength)
            return
        }
        peripheral.respond(to: first, withResult: .success)
        for data in values { receive(data) }
    }

    func peripheralManagerIsReady(toUpdateSubscribers peripheral: CBPeripheralManager) { pump() }
}
