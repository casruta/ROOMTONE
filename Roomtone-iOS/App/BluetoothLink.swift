import Foundation
import CoreBluetooth

/// One connection between two phones. The host announces the room and the guest
/// looks for it. A dropped connection ends this object, and the model makes a
/// new one. All delegates and app events run on the main queue.
final class BluetoothLink: NSObject {
    enum Event {
        case waiting, connecting, connected
        case packet(Data)
        /// How strongly we hear the other phone. Only the guest can measure this.
        case strength(Int)
        /// The connection ended. The text is set only if the person can fix something.
        case lost(String?)
    }
    private let role: RoomRole
    private let service: CBUUID
    private let writeID = CBUUID(string: LinkWire.write)
    private let notifyID = CBUUID(string: LinkWire.notify)
    private let clock: () -> Int
    private var event: ((Event) -> Void)?
    private var scanner: CBCentralManager?
    private var advertiser: CBPeripheralManager?
    private var update: CBMutableCharacteristic?
    private var subscriber: CBCentral?
    private var device: CBPeripheral?
    private var writer: CBCharacteristic?
    private var notifications: CBCharacteristic?
    private var started = false, active = false, linked = false, writing = false
    private var incoming = FrameReader()
    private var outgoing: [Data] = []
    private var serial: UInt8 = 0
    private var valueLimit = LinkWire.smallest
    private var deadline = Int.max
    var canSend: Bool { active && linked && outgoing.isEmpty && !writing }

    init(role: RoomRole, room: UUID, clock: @escaping () -> Int, event: @escaping (Event) -> Void) {
        self.role = role
        service = CBUUID(string: room.uuidString)
        self.clock = clock
        self.event = event
        super.init()
    }

    func start() {
        guard !active, event != nil else { return }
        active = true
        if role == .guest {
            scanner = CBCentralManager(delegate: self, queue: .main,
                                       options: [CBCentralManagerOptionShowPowerAlertKey: false])
        } else {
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
            manager.removeAllServices()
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
        scanner = nil
        advertiser = nil
    }

    private func lose(_ reason: String? = nil) {
        guard active else { return }
        let handler = event
        close()
        handler?(.lost(reason))
    }

    private func changed(_ state: CBManagerState) {
        guard active else { return }
        switch state {
        case .unknown: return
        case .resetting: lose(); return
        case .poweredOff: lose("Turn on Bluetooth to connect."); return
        case .unauthorized: lose("Allow Bluetooth for Roomtone in the Settings app."); return
        case .unsupported: lose("This device doesn’t have the Bluetooth that Roomtone needs."); return
        case .poweredOn: break
        @unknown default: lose(); return
        }
        guard !started else { return }
        started = true
        if role == .guest {
            scanner?.scanForPeripherals(withServices: [service],
                                        options: [CBCentralManagerScanOptionAllowDuplicatesKey: false])
            event?(.waiting)
        } else {
            let room = CBMutableService(type: service, primary: true)
            let input = CBMutableCharacteristic(type: writeID, properties: [.write],
                                                value: nil, permissions: [.writeable])
            let output = CBMutableCharacteristic(type: notifyID, properties: [.notify],
                                                 value: nil, permissions: [])
            room.characteristics = [input, output]
            update = output
            advertiser?.add(room)
        }
    }

    func send(_ data: Data) {
        guard canSend else { return }
        outgoing = LinkWire.fragments(data, id: serial, valueLimit: valueLimit)
        serial &+= 1
        deadline = clock() + 4_000
        pump()
    }

    func measure() {
        if active, linked { device?.readRSSI() }
    }

    /// Give up on a connection or a transfer that has stopped moving.
    func checkProgress() {
        guard active, clock() >= deadline else { return }
        if !outgoing.isEmpty || writing || (device != nil && !linked) { lose() } else { deadline = .max }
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
                deadline = clock() + 4_000
            }
        } else if role == .guest, !writing, let device, let writer {
            writing = true
            deadline = clock() + 4_000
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
        guard active, started, device == nil else { return }
        // iOS can move an advertised service into overflow when several apps
        // share the radio. Require an explicit match in either advertised list.
        let ordinary = advertisementData[CBAdvertisementDataServiceUUIDsKey] as? [CBUUID] ?? []
        let overflow = advertisementData[CBAdvertisementDataOverflowServiceUUIDsKey] as? [CBUUID] ?? []
        guard ordinary.contains(service) || overflow.contains(service) else { return }
        central.stopScan()
        device = peripheral
        peripheral.delegate = self
        deadline = clock() + 10_000
        central.connect(peripheral, options: nil)
        event?(.connecting)
    }

    func centralManager(_ central: CBCentralManager, didConnect peripheral: CBPeripheral) {
        guard active, peripheral === device else { return }
        peripheral.discoverServices([service])
    }

    func centralManager(_ central: CBCentralManager, didFailToConnect peripheral: CBPeripheral, error: Error?) {
        if peripheral === device { lose() }
    }

    func centralManager(_ central: CBCentralManager, didDisconnectPeripheral peripheral: CBPeripheral, error: Error?) {
        if peripheral === device { lose() }
    }
}

extension BluetoothLink: CBPeripheralDelegate {
    func peripheral(_ peripheral: CBPeripheral, didDiscoverServices error: Error?) {
        guard active, peripheral === device else { return }
        guard error == nil, let room = peripheral.services?.first(where: { $0.uuid == service })
        else { lose(); return }
        peripheral.discoverCharacteristics([writeID, notifyID], for: room)
    }

    func peripheral(_ peripheral: CBPeripheral, didDiscoverCharacteristicsFor room: CBService, error: Error?) {
        guard active, peripheral === device, room.uuid == service else { return }
        guard error == nil, let entries = room.characteristics,
              let input = entries.first(where: { $0.uuid == writeID && $0.properties.contains(.write) }),
              let output = entries.first(where: { $0.uuid == notifyID && $0.properties.contains(.notify) }),
              peripheral.maximumWriteValueLength(for: .withResponse) >= LinkWire.smallest
        else { lose(); return }
        // The with-response limit may include queued long writes. Also use
        // the smaller unqueued limit, while still requiring write responses.
        valueLimit = max(LinkWire.smallest, min(peripheral.maximumWriteValueLength(for: .withoutResponse),
                                 peripheral.maximumWriteValueLength(for: .withResponse)))
        writer = input
        notifications = output
        peripheral.setNotifyValue(true, for: output)
    }

    func peripheral(_ peripheral: CBPeripheral, didUpdateNotificationStateFor characteristic: CBCharacteristic,
                    error: Error?) {
        guard active, peripheral === device, characteristic === notifications else { return }
        guard error == nil, characteristic.isNotifying else { lose(); return }
        if !linked { linked = true; deadline = .max; event?(.connected) }
    }

    func peripheral(_ peripheral: CBPeripheral, didUpdateValueFor characteristic: CBCharacteristic, error: Error?) {
        guard active, peripheral === device, characteristic === notifications else { return }
        guard error == nil, let data = characteristic.value else { lose(); return }
        receive(data)
    }

    func peripheral(_ peripheral: CBPeripheral, didWriteValueFor characteristic: CBCharacteristic, error: Error?) {
        guard active, peripheral === device, characteristic === writer, writing else { return }
        guard error == nil else { lose(); return }
        writing = false
        pump()
    }

    func peripheral(_ peripheral: CBPeripheral, didReadRSSI RSSI: NSNumber, error: Error?) {
        // 127 means that no reading was available.
        guard active, linked, peripheral === device, error == nil, RSSI.intValue < 0 else { return }
        event?(.strength(RSSI.intValue))
    }

    func peripheral(_ peripheral: CBPeripheral, didModifyServices invalidatedServices: [CBService]) {
        if peripheral === device, invalidatedServices.contains(where: { $0.uuid == service }) {
            lose()
        }
    }
}

extension BluetoothLink: CBPeripheralManagerDelegate {
    func peripheralManagerDidUpdateState(_ peripheral: CBPeripheralManager) { changed(peripheral.state) }

    func peripheralManager(_ peripheral: CBPeripheralManager, didAdd room: CBService, error: Error?) {
        guard active, room.uuid == service else { return }
        guard error == nil else { lose(); return }
        peripheral.startAdvertising([CBAdvertisementDataServiceUUIDsKey: [service]])
    }

    func peripheralManagerDidStartAdvertising(_ peripheral: CBPeripheralManager, error: Error?) {
        guard active else { return }
        guard error == nil else { lose(); return }
        if !linked { event?(.waiting) }
    }

    func peripheralManager(_ peripheral: CBPeripheralManager, central: CBCentral,
                           didSubscribeTo characteristic: CBCharacteristic) {
        guard active, characteristic.uuid == notifyID, subscriber == nil else { return }
        guard central.maximumUpdateValueLength >= LinkWire.smallest else { lose(); return }
        valueLimit = central.maximumUpdateValueLength
        subscriber = central
        peripheral.stopAdvertising()
        linked = true
        event?(.connected)
    }

    func peripheralManager(_ peripheral: CBPeripheralManager, central: CBCentral,
                           didUnsubscribeFrom characteristic: CBCharacteristic) {
        if characteristic.uuid == notifyID, central.identifier == subscriber?.identifier {
            lose()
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
        guard values.count == requests.count, values.allSatisfy({ (LinkWire.header + 1...LinkWire.largest).contains($0.count) }) else {
            peripheral.respond(to: first, withResult: .invalidAttributeValueLength)
            return
        }
        peripheral.respond(to: first, withResult: .success)
        for data in values { receive(data) }
    }

    func peripheralManagerIsReady(toUpdateSubscribers peripheral: CBPeripheralManager) { pump() }
}
