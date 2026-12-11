package androidmanager.os;

#if android
import androidmanager.jni.JNICache;
#end

enum abstract StandbyBucket(Int) from Int to Int {
	var UNKNOWN = -1;
	var EXEMPTED = 5;
	var ACTIVE = 10;
	var WORKING_SET = 20;
	var FREQUENT = 30;
	var RARE = 40;
	var RESTRICTED = 45;
}

class BackgroundState {
	private static inline final CLASS:String = "androidmanager/BackgroundState";

	public static var ignoringBatteryOptimizations(get, never):Bool;
	public static var backgroundRestricted(get, never):Bool;
	public static var standbyBucket(get, never):StandbyBucket;
	public static var lowRamDevice(get, never):Bool;
	public static var largeMemoryClass(get, never):Int;

	public static function openBatteryOptimizationSettings():Bool
		return invoke("openBatteryOptimizationSettings", "()Z", [], false);

	public static function openAppBatterySettings():Bool
		return invoke("openAppBatterySettings", "()Z", [], false);

	public static function standbyBucketName():String {
		return switch (standbyBucket) {
			case EXEMPTED: "exempted";
			case ACTIVE: "active";
			case WORKING_SET: "working_set";
			case FREQUENT: "frequent";
			case RARE: "rare";
			case RESTRICTED: "restricted";
			default: "unknown";
		}
	}

	private static function get_ignoringBatteryOptimizations():Bool
		return invoke("isIgnoringBatteryOptimizations", "()Z", [], true);

	private static function get_backgroundRestricted():Bool
		return invoke("isBackgroundRestricted", "()Z", [], false);

	private static function get_standbyBucket():StandbyBucket
		return invoke("getStandbyBucket", "()I", [], -1);

	private static function get_lowRamDevice():Bool
		return invoke("isLowRamDevice", "()Z", [], false);

	private static function get_largeMemoryClass():Int
		return invoke("getMemoryClass", "()I", [], 0);

	private static function invoke(method:String, signature:String, args:Array<Dynamic>, ?fallback:Dynamic):Dynamic {
		#if android
		return JNICache.call(CLASS, method, signature, args, fallback);
		#else
		return fallback;
		#end
	}
}
