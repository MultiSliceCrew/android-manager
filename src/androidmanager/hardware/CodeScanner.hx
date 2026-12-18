package androidmanager.hardware;

import androidmanager.tools.Poller;
#if android
import androidmanager.jni.JNICache;
#end
import haxe.Json;
import lime.app.Event;

enum abstract BarcodeFormat(String) from String to String {
	var QR = "qr";
	var AZTEC = "aztec";
	var CODE_128 = "code128";
	var CODE_39 = "code39";
	var CODE_93 = "code93";
	var CODABAR = "codabar";
	var DATA_MATRIX = "dataMatrix";
	var EAN_13 = "ean13";
	var EAN_8 = "ean8";
	var ITF = "itf";
	var PDF_417 = "pdf417";
	var UPC_A = "upcA";
	var UPC_E = "upcE";
	var UNKNOWN = "unknown";
}

enum abstract BarcodeKind(String) from String to String {
	var URL = "url";
	var TEXT = "text";
	var WIFI = "wifi";
	var EMAIL = "email";
	var PHONE = "phone";
	var SMS = "sms";
	var GEO = "geo";
	var CONTACT = "contact";
	var CALENDAR = "calendar";
	var PRODUCT = "product";
	var ISBN = "isbn";
	var LICENSE = "license";
	var UNKNOWN = "unknown";
}

typedef ScanOptions = {
	@:optional var formats:Array<BarcodeFormat>;
	@:optional var autoZoom:Bool;
	@:optional var manualInput:Bool;
}

typedef ScanResult = {
	var ok:Bool;
	var canceled:Bool;
	var error:String;
	@:optional var value:String;
	@:optional var display:String;
	@:optional var format:BarcodeFormat;
	@:optional var kind:BarcodeKind;
	@:optional var url:String;
	@:optional var wifi:{ssid:String, password:String, encryption:Int};
}

class CodeScanner {
	private static inline final CLASS:String = "androidmanager/CodeScanner";

	public static var onScan(default, null):Event<ScanResult->Void> = new Event<ScanResult->Void>();
	public static var onReady(default, null):Event<(Bool, String) -> Void> = new Event<(Bool, String) -> Void>();

	public static var available(get, never):Bool;
	public static var scanning(get, never):Bool;
	public static var lastResult(default, null):Null<ScanResult> = null;

	private static var waiting:Int = 0;
	private static var polling:Bool = false;
	private static var callbacks:Array<ScanResult->Void> = [];

	public static function scan(?options:ScanOptions, ?callback:ScanResult->Void):Bool {
		if (options == null)
			options = {};

		final formats:String = options.formats != null && options.formats.length > 0 ? Json.stringify(options.formats) : "";
		if (!invoke("scan", "(Ljava/lang/String;ZZ)Z", [formats, options.autoZoom == true, options.manualInput == true], false))
			return false;

		if (callback != null)
			callbacks.push(callback);
		watch();
		return true;
	}

	public static function scanQR(callback:Null<String>->Void):Bool {
		return scan({formats: [QR], autoZoom: true}, function(result:ScanResult):Void {
			callback(result.ok ? result.value : null);
		});
	}

	public static function prepare():Bool {
		if (!invoke("prepare", "()Z", [], false))
			return false;
		watch();
		return true;
	}

	public static function poll():Void {
		final content:Null<String> = invoke("pollEvents", "()Ljava/lang/String;", [], "");
		if (content == null || content.length == 0)
			return;

		var events:Array<Dynamic> = [];
		try {
			events = Json.parse(content);
		} catch (e:Dynamic) {
			return;
		}

		for (event in events) {
			waiting--;
			switch (Std.string(event.type)) {
				case "scan":
					final result:ScanResult = event;
					lastResult = result;
					onScan.dispatch(result);
					final pending:Array<ScanResult->Void> = callbacks;
					callbacks = [];
					for (callback in pending)
						callback(result);
				case "ready":
					onReady.dispatch(event.ok == true, event.error);
			}
		}
	}

	private static function watch():Void {
		waiting++;
		if (polling)
			return;

		polling = true;
		Poller.add(function():Bool {
			poll();
			if (waiting > 0)
				return false;
			waiting = 0;
			polling = false;
			return true;
		});
	}

	private static function get_available():Bool
		return invoke("isAvailable", "()Z", [], false);

	private static function get_scanning():Bool
		return invoke("isScanning", "()Z", [], false);

	private static function invoke(method:String, signature:String, args:Array<Dynamic>, ?fallback:Dynamic):Dynamic {
		#if android
		return JNICache.call(CLASS, method, signature, args, fallback);
		#else
		return fallback;
		#end
	}
}
