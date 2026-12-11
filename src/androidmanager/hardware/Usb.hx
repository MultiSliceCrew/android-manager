package androidmanager.hardware;

import androidmanager.tools.Poller;
#if android
import androidmanager.jni.JNICache;
#end
import lime.app.Event;

typedef UsbDeviceInfo = {
	var id:Int;
	var name:String;
	var vendorId:Int;
	var productId:Int;
	var product:String;
	var manufacturer:String;
	var kind:String;
	var interfaces:Int;
	var permission:Bool;
}

class Usb {
	private static inline final CLASS:String = "androidmanager/UsbDevices";

	public static var onAttached(default, null):Event<UsbDeviceInfo->Void> = new Event<UsbDeviceInfo->Void>();
	public static var onDetached(default, null):Event<UsbDeviceInfo->Void> = new Event<UsbDeviceInfo->Void>();

	public static var count(get, never):Int;
	public static var hostSupported(get, never):Bool;
	public static var listening(default, null):Bool = false;

	static var polling:Bool = false;

	public static function devices():Array<UsbDeviceInfo>
		return parse(invoke("listDevices", "()Ljava/lang/String;", [], "[]"), []);

	public static function find(vendorId:Int, ?productId:Int):Null<UsbDeviceInfo> {
		for (device in devices())
			if (device.vendorId == vendorId && (productId == null || device.productId == productId))
				return device;
		return null;
	}

	public static function startListening():Bool {
		listening = invoke("startListening", "()Z", [], false);
		if (listening && !polling) {
			polling = true;
			Poller.add(function():Bool {
				if (!listening) {
					polling = false;
					return true;
				}
				poll();
				return false;
			});
		}
		return listening;
	}

	public static function stopListening():Void {
		listening = false;
		invoke("stopListening", "()V", []);
	}

	public static function poll():Void {
		final events:Array<Dynamic> = parse(invoke("pollEvents", "()Ljava/lang/String;", [], ""), []);
		for (event in events) {
			if (event.type == "attached")
				onAttached.dispatch(event.device);
			else
				onDetached.dispatch(event.device);
		}
	}

	private static function parse<T>(content:Null<String>, fallback:T):T {
		if (content == null || content.length == 0)
			return fallback;
		try {
			final result:Null<T> = haxe.Json.parse(content);
			return result != null ? result : fallback;
		} catch (e:Dynamic) {
			return fallback;
		}
	}

	private static function get_count():Int
		return invoke("getCount", "()I", [], 0);

	private static function get_hostSupported():Bool
		return invoke("hasHost", "()Z", [], false);

	private static function invoke(method:String, signature:String, args:Array<Dynamic>, ?fallback:Dynamic):Dynamic {
		#if android
		return JNICache.call(CLASS, method, signature, args, fallback);
		#else
		return fallback;
		#end
	}
}
