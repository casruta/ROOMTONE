// Test doubles for the subset of Core Bluetooth used by Roomtone. No system
// radios, distances, UI rendering or OS scheduling are represented here.
import Foundation

protocol ObservableObject {}
@propertyWrapper struct Published<Value> { var wrappedValue: Value }
let CBCentralManagerOptionShowPowerAlertKey = "alert"
let CBPeripheralManagerOptionShowPowerAlertKey = "alert"
let CBCentralManagerScanOptionAllowDuplicatesKey = "duplicates"
let CBAdvertisementDataServiceUUIDsKey = "services"
let CBAdvertisementDataOverflowServiceUUIDsKey = "overflow"
enum CBManagerState { case unknown, resetting, poweredOff, unauthorized, unsupported, poweredOn }
enum CBCharacteristicWriteType { case withResponse, withoutResponse }
enum CBATTError { enum Code { case success, writeNotPermitted, readNotPermitted, invalidOffset, invalidAttributeValueLength } }
struct CBUUID: Equatable { let string: String }
struct CBCharacteristicProperties: OptionSet {
    let rawValue: Int
    static let write = Self(rawValue: 1), notify = Self(rawValue: 2)
}
struct CBAttributePermissions: OptionSet {
    let rawValue: Int
    static let writeable = Self(rawValue: 1)
}
class CBService {
    let uuid: CBUUID
    var characteristics: [CBCharacteristic]?
    init(type: CBUUID, primary: Bool) { precondition(primary); uuid = type }
}
class CBMutableService: CBService {}
class CBCharacteristic {
    let uuid: CBUUID, properties: CBCharacteristicProperties
    var value: Data?, isNotifying = false
    init(type: CBUUID, properties: CBCharacteristicProperties, value: Data?, permissions: CBAttributePermissions) {
        uuid = type
        self.properties = properties
        precondition(value == nil)
        precondition(properties == .notify ? permissions.isEmpty : permissions == .writeable)
    }
}
class CBMutableCharacteristic: CBCharacteristic {}
class CBCentral {
    let identifier = UUID()
    var maximumUpdateValueLength: Int { Air.valueLimit }
    weak var device: CBPeripheral?
}
struct CBATTRequest {
    let central: CBCentral, characteristic: CBCharacteristic, offset: Int, value: Data?
}

protocol CBCentralManagerDelegate: AnyObject {
    func centralManagerDidUpdateState(_ manager: CBCentralManager)
    func centralManager(_ manager: CBCentralManager, didDiscover peripheral: CBPeripheral,
                        advertisementData: [String: Any], rssi: NSNumber)
    func centralManager(_ manager: CBCentralManager, didConnect peripheral: CBPeripheral)
    func centralManager(_ manager: CBCentralManager, didFailToConnect peripheral: CBPeripheral, error: Error?)
    func centralManager(_ manager: CBCentralManager, didDisconnectPeripheral peripheral: CBPeripheral, error: Error?)
}
protocol CBPeripheralManagerDelegate: AnyObject {
    func peripheralManagerDidUpdateState(_ manager: CBPeripheralManager)
    func peripheralManager(_ manager: CBPeripheralManager, didAdd service: CBService, error: Error?)
    func peripheralManagerDidStartAdvertising(_ manager: CBPeripheralManager, error: Error?)
    func peripheralManager(_ manager: CBPeripheralManager, central: CBCentral, didSubscribeTo characteristic: CBCharacteristic)
    func peripheralManager(_ manager: CBPeripheralManager, central: CBCentral, didUnsubscribeFrom characteristic: CBCharacteristic)
    func peripheralManager(_ manager: CBPeripheralManager, didReceiveRead request: CBATTRequest)
    func peripheralManager(_ manager: CBPeripheralManager, didReceiveWrite requests: [CBATTRequest])
    func peripheralManagerIsReady(toUpdateSubscribers manager: CBPeripheralManager)
}
protocol CBPeripheralDelegate: AnyObject {
    func peripheral(_ device: CBPeripheral, didDiscoverServices error: Error?)
    func peripheral(_ device: CBPeripheral, didDiscoverCharacteristicsFor service: CBService, error: Error?)
    func peripheral(_ device: CBPeripheral, didUpdateNotificationStateFor characteristic: CBCharacteristic, error: Error?)
    func peripheral(_ device: CBPeripheral, didUpdateValueFor characteristic: CBCharacteristic, error: Error?)
    func peripheral(_ device: CBPeripheral, didWriteValueFor characteristic: CBCharacteristic, error: Error?)
    func peripheral(_ device: CBPeripheral, didReadRSSI RSSI: NSNumber, error: Error?)
    func peripheral(_ device: CBPeripheral, didModifyServices invalidatedServices: [CBService])
}

enum Air {
    static var now = 0
    static var centrals = [CBCentralManager](), hosts = [CBPeripheralManager]()
    static var work = [() -> Void]()
    static var overflow = false
    static var valueLimit = 20, rssi = -60
    static var drops = 0, tx = 0, writes = 0, responses = 0, pauses = 0
    static var stall = false, bluetoothOff = false, connections = 0
    static func reset() {
        drain()
        precondition(centrals.allSatisfy { !$0.isScanning && $0.delegate == nil })
        precondition(hosts.allSatisfy { !$0.isAdvertising && $0.delegate == nil })
        centrals = []; hosts = []; now = 0; drops = 0; tx = 0; writes = 0; responses = 0; pauses = 0
        stall = false; bluetoothOff = false; connections = 0; overflow = false; valueLimit = 20; rssi = -60
    }
    /// The phones move out of range. Neither side says goodbye.
    static func outOfRange() {
        for central in centrals {
            guard let peer = central.linkedTo, let notify = peer.notify else { continue }
            central.linkedTo = nil
            peer.host.picked = nil
            peer.host.delegate?.peripheralManager(peer.host, central: peer.central, didUnsubscribeFrom: notify)
            central.delegate?.centralManager(central, didDisconnectPeripheral: peer, error: nil)
        }
        drain()
    }
    static func post(_ action: @escaping () -> Void) { work.append(action) }
    static func drain() {
        var count = 0
        while !work.isEmpty { count += 1; precondition(count < 2_000); work.removeFirst()() }
    }
    static func step(_ ms: Int, _ models: SessionModel...) {
        for _ in 0..<ms/100 {
            now += 100
            for m in models { m.tick() }
            drain()
            for host in hosts where host.isAdvertising {
                for scan in centrals where scan.isScanning && scan.filter == host.adID {
                    let peer = CBPeripheral(host: host)
                    scan.delegate?.centralManager(scan, didDiscover: peer,
                        advertisementData: [overflow ? CBAdvertisementDataOverflowServiceUUIDsKey : CBAdvertisementDataServiceUUIDsKey:[host.adID!]], rssi: -59)
                }
            }
            drain()
        }
    }
}
class CBCentralManager {
    var state = Air.bluetoothOff ? CBManagerState.poweredOff : .poweredOn
    var isScanning = false
    var filter: CBUUID?
    var linkedTo: CBPeripheral?
    weak var delegate: CBCentralManagerDelegate?
    init(delegate: CBCentralManagerDelegate?, queue: DispatchQueue?, options: [String: Any]?) {
        self.delegate = delegate
        Air.centrals.append(self)
        Air.post { self.delegate?.centralManagerDidUpdateState(self) }
    }
    func scanForPeripherals(withServices ids: [CBUUID]?, options: [String: Any]?) {
        precondition(ids?.count == 1)
        filter = ids?.first
        isScanning = true
    }
    func stopScan() { isScanning = false }
    func connect(_ peripheral: CBPeripheral, options: [String: Any]?) {
        Air.connections += 1
        precondition(!isScanning)
        linkedTo = peripheral
        Air.post { self.delegate?.centralManager(self,didConnect:peripheral) }
    }
    func cancelPeripheralConnection(_ peer: CBPeripheral) {
        linkedTo = nil
        guard let receiver = peer.notify else { return }
        Air.post {
            peer.host.delegate?.peripheralManager(peer.host, central: peer.central, didUnsubscribeFrom: receiver)
        }
    }
}
class CBPeripheralManager {
    var state = Air.bluetoothOff ? CBManagerState.poweredOff : .poweredOn
    weak var delegate: CBPeripheralManagerDelegate?
    var isAdvertising = false, adID: CBUUID?, service: CBMutableService?
    var picked: CBCentral?
    var answer: CBATTError.Code?
    init(delegate: CBPeripheralManagerDelegate?, queue: DispatchQueue?, options: [String: Any]?) {
        self.delegate = delegate
        Air.hosts.append(self)
        Air.post { self.delegate?.peripheralManagerDidUpdateState(self) }
    }
    func startAdvertising(_ data: [String: Any]?) {
        let ids = data?[CBAdvertisementDataServiceUUIDsKey] as? [CBUUID]
        precondition(data?.count == 1 && ids?.count == 1 && !isAdvertising)
        adID = ids?.first
        isAdvertising = true
        Air.post { self.delegate?.peripheralManagerDidStartAdvertising(self,error:nil) }
    }
    func stopAdvertising() { isAdvertising = false }
    func add(_ item: CBMutableService) {
        service = item
        Air.post { self.delegate?.peripheralManager(self,didAdd:item,error:nil) }
    }
    func removeAllServices() {
        if let s = service, let peer = picked?.device {
            Air.post { peer.delegate?.peripheral(peer,didModifyServices:[s]) }
        }
        service = nil
    }
    func respond(to: CBATTRequest, withResult result: CBATTError.Code) {
        Air.responses += 1
        answer = result
    }
    func updateValue(_ data: Data, for item: CBMutableCharacteristic, onSubscribedCentrals list: [CBCentral]?) -> Bool {
        precondition(list?.count == 1 && list?.first === picked)
        precondition(data.count <= Air.valueLimit)
        Air.tx += 1
        if Air.tx % 5 == 0 {
            Air.pauses += 1
            Air.post { self.delegate?.peripheralManagerIsReady(toUpdateSubscribers:self) }
            return false
        }
        if Air.drops > 0 { Air.drops -= 1; return true }
        let peer = picked!.device!
        Air.post {
            item.value = data
            peer.delegate?.peripheral(peer,didUpdateValueFor:item,error:nil)
        }
        return true
    }
}
class CBPeripheral {
    weak var delegate: CBPeripheralDelegate?
    let host: CBPeripheralManager, central = CBCentral()
    var services: [CBService]?, notify: CBCharacteristic?
    init(host: CBPeripheralManager) { self.host = host; central.device = self }
    func discoverServices(_ ids: [CBUUID]?) {
        services = host.service.map { [$0] } ?? []
        precondition(services!.allSatisfy { $0.uuid == ids?.first })
        Air.post { self.delegate?.peripheral(self,didDiscoverServices:nil) }
    }
    func discoverCharacteristics(_ ids: [CBUUID]?, for service: CBService) {
        precondition(ids?.count == 2)
        Air.post { self.delegate?.peripheral(self,didDiscoverCharacteristicsFor:service,error:nil) }
    }
    func setNotifyValue(_ on: Bool, for item: CBCharacteristic) {
        precondition(on && item.properties == .notify)
        notify = item
        host.picked = central
        Air.post {
            self.host.delegate?.peripheralManager(self.host,central:self.central,didSubscribeTo:item)
            item.isNotifying = true
            self.delegate?.peripheral(self,didUpdateNotificationStateFor:item,error:nil)
        }
    }
    func readRSSI() {
        let value = NSNumber(value: Air.rssi)
        Air.post { self.delegate?.peripheral(self, didReadRSSI: value, error: nil) }
    }
    func maximumWriteValueLength(for kind: CBCharacteristicWriteType) -> Int { kind == .withResponse ? 512 : Air.valueLimit }
    func writeValue(_ data: Data, for item: CBCharacteristic, type: CBCharacteristicWriteType) {
        precondition(type == .withResponse && data.count <= Air.valueLimit)
        Air.writes += 1
        if Air.stall { return }
        Air.post {
            let request = CBATTRequest(central:self.central,characteristic:item,offset:0,value:data)
            self.host.answer = nil
            self.host.delegate?.peripheralManager(self.host,didReceiveWrite:[request])
            if self.host.answer == .success {
                self.delegate?.peripheral(self,didWriteValueFor:item,error:nil)
            }
        }
    }
}
