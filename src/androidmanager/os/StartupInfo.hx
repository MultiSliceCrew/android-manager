package androidmanager.os;

#if android
import androidmanager.jni.JNICache;
#end
import haxe.Json;

enum abstract StartType(Int) from Int to Int {
	var UNSET = 0;
	var COLD = 1;
	var WARM = 2;
	var HOT = 3;
}

typedef StartRecord = {
	var startType:StartType;
	var startupState:Int;
	var reason:Int;
	var launchMode:Int;
	var wasForceStopped:Bool;
	var pid:Int;
	var timestamps:Map<Int, Float>;
}

/**
	How and how fast the app started. `reportFullyDrawn` tells Android when the game is really ready,
	which feeds the startup times in Play Console, and `history` reads past starts on Android 15 and newer.
**/
class StartupInfo {
	static inline final CLASS:String = "androidmanager/StartupInfo";

	public static inline final TIMESTAMP_LAUNCH:Int = 0;
	public static inline final TIMESTAMP_FORK:Int = 1;
	public static inline final TIMESTAMP_APPLICATION_ONCREATE:Int = 2;
	public static inline final TIMESTAMP_BIND_APPLICATION:Int = 3;
	public static inline final TIMESTAMP_FIRST_FRAME:Int = 4;
	public static inline final TIMESTAMP_FULLY_DRAWN:Int = 5;

	/**
		First key free for the app's own timestamps, up to 30.
	**/
	public static inline final TIMESTAMP_RESERVED_RANGE_DEVELOPER_START:Int = 21;

	/**
		Milliseconds since the process started, -1 before Android 7.
	**/
	public static var processUptime(get, never):Float;

	public static var supported(get, never):Bool;

	public static var reported(get, never):Bool;

	/**
		Call once the first real screen is ready, like after the title loaded.
	**/
	public static function reportFullyDrawn():Bool {
		#if android
		return JNICache.call(CLASS, "reportFullyDrawn", "()Z", [], false);
		#else
		return false;
		#end
	}

	/**
		Saves a startup step under `key` (21 to 30) for this start, on Android 15 and newer.
	**/
	public static function mark(key:Int):Bool {
		#if android
		if (key < TIMESTAMP_RESERVED_RANGE_DEVELOPER_START || key > 30)
			return false;
		return JNICache.call(CLASS, "addTimestamp", "(I)Z", [key], false);
		#else
		return false;
		#end
	}

	/**
		The last starts, newest first, on Android 15 and newer. Timestamps are in milliseconds.
	**/
	public static function history(max:Int = 5):Array<StartRecord> {
		#if android
		try {
			final raw:Null<String> = JNICache.call(CLASS, "getStartInfos", "(I)Ljava/lang/String;", [max], "[]");
			final list:Array<Dynamic> = raw == null ? [] : Json.parse(raw);
			return [
				for (item in list) {
					final stamps:Map<Int, Float> = [];
					if (item.timestamps != null)
						for (field in Reflect.fields(item.timestamps))
							stamps.set(Std.parseInt(field), Reflect.field(item.timestamps, field));
					{
						startType: Std.int(item.startType),
						startupState: Std.int(item.startupState),
						reason: Std.int(item.reason),
						launchMode: Std.int(item.launchMode),
						wasForceStopped: item.wasForceStopped == true,
						pid: Std.int(item.pid),
						timestamps: stamps
					}
				}
			];
		} catch (e:Dynamic) {
			return [];
		}
		#else
		return [];
		#end
	}

	/**
		Milliseconds from launch to the first frame of the newest start, or -1 when unknown.
	**/
	public static function lastLaunchTime():Float {
		final records:Array<StartRecord> = history(1);
		if (records.length == 0)
			return -1;
		final stamps:Map<Int, Float> = records[0].timestamps;
		if (!stamps.exists(TIMESTAMP_LAUNCH))
			return -1;
		final end:Null<Float> = stamps.exists(TIMESTAMP_FULLY_DRAWN) ? stamps.get(TIMESTAMP_FULLY_DRAWN) : stamps.get(TIMESTAMP_FIRST_FRAME);
		return end == null ? -1 : end - stamps.get(TIMESTAMP_LAUNCH);
	}

	public static function describe():String {
		final records:Array<StartRecord> = history(1);
		final type:String = records.length == 0 ? "unknown" : switch (records[0].startType) {
			case COLD: "cold";
			case WARM: "warm";
			case HOT: "hot";
			default: "unknown";
		}
		final launch:Float = lastLaunchTime();
		final uptime:Float = processUptime;
		return '$type start' + (launch >= 0 ? ', ${Math.round(launch)} ms to draw' : '') + (uptime >= 0 ? ', up ${Math.round(uptime / 1000)} s' : '');
	}

	static function get_processUptime():Float {
		#if android
		return JNICache.call(CLASS, "getProcessUptime", "()D", [], -1.0);
		#else
		return -1;
		#end
	}

	static function get_supported():Bool {
		#if android
		return JNICache.call(CLASS, "isStartInfoSupported", "()Z", [], false);
		#else
		return false;
		#end
	}

	static function get_reported():Bool {
		#if android
		return JNICache.call(CLASS, "wasReported", "()Z", [], false);
		#else
		return false;
		#end
	}
}
