package androidmanager.net;

#if android
import androidmanager.jni.JNICache;
#end
import haxe.Json;

typedef LocalAddress = {
	var address:String;
	var ipv6:Bool;
	var linkLocal:Bool;
	var siteLocal:Bool;
	var iface:String;
	var wifi:Bool;
	var hotspot:Bool;
}

typedef WifiDetails = {
	var enabled:Bool;
	var connected:Bool;
	var ?rssi:Int;
	var ?signal:Int;
	var ?linkSpeed:Int;
	var ?frequency:Int;
	var ?band:String;
	var ?txSpeed:Int;
	var ?rxSpeed:Int;
	var ?standard:Int;
	var ?gateway:String;
	var ?dns:Array<String>;
	var ?prefixLength:Int;
	var address:String;
	var multicastLocked:Bool;
	var wifiLocked:Bool;
}

/**
	Local network details for LAN play: this device's address, Wi-Fi quality, and the locks Android needs
	so UDP discovery packets arrive and Wi-Fi stays fast while playing online.
**/
class LocalNetwork {
	static inline final CLASS:String = "androidmanager/LocalNetwork";

	/**
		The device's IPv4 address on Wi-Fi or Ethernet, empty when there is none.
	**/
	public static var address(get, never):String;

	public static var broadcastAddress(get, never):String;

	public static var multicastLocked(get, never):Bool;

	public static var wifiLocked(get, never):Bool;

	public static function addresses():Array<LocalAddress> {
		#if android
		try {
			final raw:Null<String> = JNICache.call(CLASS, "getAddresses", "()Ljava/lang/String;", [], "[]");
			final list:Array<Dynamic> = raw == null ? [] : Json.parse(raw);
			return [
				for (item in list)
					{
						address: item.address,
						ipv6: item.ipv6 == true,
						linkLocal: item.linkLocal == true,
						siteLocal: item.siteLocal == true,
						iface: Reflect.field(item, "interface"),
						wifi: item.wifi == true,
						hotspot: item.hotspot == true
					}
			];
		} catch (e:Dynamic) {
			return [];
		}
		#else
		return [];
		#end
	}

	public static function wifi():Null<WifiDetails> {
		#if android
		try {
			final raw:Null<String> = JNICache.call(CLASS, "getWifiInfo", "()Ljava/lang/String;", [], "null");
			return raw == null ? null : Json.parse(raw);
		} catch (e:Dynamic) {
			return null;
		}
		#else
		return null;
		#end
	}

	/**
		Lets broadcast and multicast packets reach the app. Without it many phones drop LAN discovery replies.
	**/
	public static function acquireMulticastLock():Bool {
		#if android
		return JNICache.call(CLASS, "acquireMulticastLock", "()Z", [], false);
		#else
		return false;
		#end
	}

	public static function releaseMulticastLock():Void {
		#if android
		JNICache.call(CLASS, "releaseMulticastLock", "()V", [], null);
		#end
	}

	/**
		Keeps Wi-Fi awake and, on Android 10 and newer with `lowLatency`, in low latency mode while the screen is on.
	**/
	public static function acquireWifiLock(lowLatency:Bool = true):Bool {
		#if android
		return JNICache.call(CLASS, "acquireWifiLock", "(Z)Z", [lowLatency], false);
		#else
		return false;
		#end
	}

	public static function releaseWifiLock():Void {
		#if android
		JNICache.call(CLASS, "releaseWifiLock", "()V", [], null);
		#end
	}

	/**
		Wi-Fi signal as 0 to 4 bars, -1 when not on Wi-Fi.
	**/
	public static function signalBars():Int {
		final info:Null<WifiDetails> = wifi();
		return info != null && info.connected && info.signal != null ? info.signal : -1;
	}

	/**
		A short line like `Wi-Fi 5GHz, 3/4 bars, 433 Mbps, 192.168.0.12`.
	**/
	public static function describe():String {
		final info:Null<WifiDetails> = wifi();
		if (info == null) return "unknown";
		if (!info.connected) return address.length > 0 ? 'not on Wi-Fi, ${address}' : (info.enabled ? 'Wi-Fi on, not connected' : 'Wi-Fi off');
		final parts:Array<String> = ['Wi-Fi${info.band != null && info.band.length > 0 ? ' ' + info.band : ''}'];
		if (info.signal != null) parts.push('${info.signal}/4 bars');
		if (info.linkSpeed != null && info.linkSpeed > 0) parts.push('${info.linkSpeed} Mbps');
		if (info.address.length > 0) parts.push(info.address);
		return parts.join(', ');
	}

	static function get_address():String {
		#if android
		final value:Null<String> = JNICache.call(CLASS, "getLocalAddress", "()Ljava/lang/String;", [], "");
		return value ?? "";
		#else
		return "";
		#end
	}

	static function get_broadcastAddress():String {
		#if android
		final value:Null<String> = JNICache.call(CLASS, "getBroadcastAddress", "()Ljava/lang/String;", [], "255.255.255.255");
		return value ?? "255.255.255.255";
		#else
		return "255.255.255.255";
		#end
	}

	static function get_multicastLocked():Bool {
		#if android
		return JNICache.call(CLASS, "isMulticastLocked", "()Z", [], false);
		#else
		return false;
		#end
	}

	static function get_wifiLocked():Bool {
		#if android
		return JNICache.call(CLASS, "isWifiLocked", "()Z", [], false);
		#else
		return false;
		#end
	}
}
