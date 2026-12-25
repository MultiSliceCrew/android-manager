package androidmanager.os;

#if android
import androidmanager.jni.JNICache;
#end
import haxe.Json;
import haxe.Timer;
import lime.app.Event;

enum abstract StandbyBucket(Int) from Int to Int {
	var UNKNOWN = -1;
	var EXEMPTED = 5;
	var ACTIVE = 10;
	var WORKING_SET = 20;
	var FREQUENT = 30;
	var RARE = 40;
	var RESTRICTED = 45;
	var NEVER = 50;

	public function toString():String {
		return switch (this) {
			case EXEMPTED: "exempted";
			case ACTIVE: "active";
			case WORKING_SET: "working set";
			case FREQUENT: "frequent";
			case RARE: "rare";
			case RESTRICTED: "restricted";
			case NEVER: "never";
			default: "unknown";
		}
	}
}

enum abstract DataSaverStatus(Int) from Int to Int {
	var DISABLED = 1;
	var ALLOWED = 2;
	var ENABLED = 3;
}

typedef RestrictionInfo = {
	var standbyBucket:StandbyBucket;
	var backgroundRestricted:Bool;
	var dataSaver:DataSaverStatus;
	var metered:Bool;
	var powerSave:Bool;
	var batteryOptimized:Bool;
	var lowRam:Bool;
	var memoryClass:Int;
	var largeMemoryClass:Int;
	var largeHeap:Bool;
	var heapLimit:Float;
}

class AppRestrictions {
	private static inline final CLASS:String = "androidmanager/AppRestrictions";

	public static var onChange(default, null):Event<RestrictionInfo->Void> = new Event<RestrictionInfo->Void>();

	public static var standbyBucket(get, never):StandbyBucket;
	public static var backgroundRestricted(get, never):Bool;
	public static var dataSaver(get, never):DataSaverStatus;
	public static var dataRestricted(get, never):Bool;
	public static var metered(get, never):Bool;
	public static var lowRam(get, never):Bool;
	public static var memoryClass(get, never):Int;
	public static var largeMemoryClass(get, never):Int;
	public static var heapLimit(get, never):Float;
	public static var watching(get, never):Bool;

	static var timer:Null<Timer> = null;
	static var last:Null<String> = null;

	public static function info():RestrictionInfo {
		var result:RestrictionInfo = {
			standbyBucket: ACTIVE,
			backgroundRestricted: false,
			dataSaver: DISABLED,
			metered: false,
			powerSave: false,
			batteryOptimized: false,
			lowRam: false,
			memoryClass: 0,
			largeMemoryClass: 0,
			largeHeap: false,
			heapLimit: 0
		};
		var raw:Null<String> = invoke("getInfo", "()Ljava/lang/String;", [], "{}");
		try {
			var parsed:Dynamic = Json.parse(raw != null && raw != "" ? raw : "{}");
			for (field in Reflect.fields(parsed))
				Reflect.setField(result, field, Reflect.field(parsed, field));
		} catch (e:Dynamic) {}
		return result;
	}

	public static function warnings(?value:RestrictionInfo):Array<String> {
		var current:RestrictionInfo = value != null ? value : info();
		var result:Array<String> = [];
		if (current.backgroundRestricted)
			result.push("background activity is restricted");
		if ((current.standbyBucket : Int) >= (RARE : Int))
			result.push('app standby bucket is ${(current.standbyBucket : StandbyBucket).toString()}');
		if (current.dataSaver == ENABLED)
			result.push("data saver blocks background data");
		if (current.powerSave)
			result.push("battery saver is on");
		if (current.lowRam)
			result.push("low RAM device");
		return result;
	}

	public static function startWatching(intervalSeconds:Float = 5):Void {
		stopWatching();
		last = Json.stringify(info());
		timer = new Timer(Std.int(Math.max(1, intervalSeconds) * 1000));
		timer.run = poll;
	}

	public static function stopWatching():Void {
		if (timer != null)
			timer.stop();
		timer = null;
	}

	public static function openDataSaverSettings():Bool
		return invoke("openDataSaverSettings", "()Z", [], false);

	public static function openBatterySettings():Bool
		return invoke("openBatterySettings", "()Z", [], false);

	public static function openAppSettings():Bool
		return invoke("openAppSettings", "()Z", [], false);

	static function poll():Void {
		var current:RestrictionInfo = info();
		var key:String = Json.stringify(current);
		if (key == last)
			return;
		last = key;
		onChange.dispatch(current);
	}

	private static function get_standbyBucket():StandbyBucket
		return invoke("getStandbyBucket", "()I", [], 10);

	private static function get_backgroundRestricted():Bool
		return invoke("isBackgroundRestricted", "()Z", [], false);

	private static function get_dataSaver():DataSaverStatus
		return invoke("getDataSaverStatus", "()I", [], 1);

	private static function get_dataRestricted():Bool
		return dataSaver == ENABLED;

	private static function get_metered():Bool
		return invoke("isMeteredNetwork", "()Z", [], false);

	private static function get_lowRam():Bool
		return invoke("isLowRamDevice", "()Z", [], false);

	private static function get_memoryClass():Int
		return invoke("getMemoryClass", "()I", [], 0);

	private static function get_largeMemoryClass():Int
		return invoke("getLargeMemoryClass", "()I", [], 0);

	private static function get_heapLimit():Float
		return invoke("getHeapLimit", "()D", [], 0.0);

	private static function get_watching():Bool
		return timer != null;

	private static function invoke(method:String, signature:String, args:Array<Dynamic>, ?fallback:Dynamic):Dynamic {
		#if android
		return JNICache.call(CLASS, method, signature, args, fallback);
		#else
		return fallback;
		#end
	}
}
