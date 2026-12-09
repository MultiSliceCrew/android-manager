package androidmanager.os;

#if android
import androidmanager.jni.JNICache;
#end
import haxe.Json;
import lime.app.Event;

enum abstract TrimLevel(Int) from Int to Int
{
	var NONE = 0;
	var RUNNING_MODERATE = 5;
	var RUNNING_LOW = 10;
	var RUNNING_CRITICAL = 15;
	var UI_HIDDEN = 20;
	var BACKGROUND = 40;
	var MODERATE = 60;
	var COMPLETE = 80;

	public var severity(get, never):Int;

	function get_severity():Int
	{
		return switch (this)
		{
			case 0: 0;
			case 5 | 20 | 40: 1;
			case 10 | 60: 2;
			default: 3;
		}
	}
}

typedef MemoryPressureEvent = {
	var level:Int;
	var highest:Int;
	var events:Int;
	var lastEventMillis:Float;
	var lowMemory:Bool;
	var running:Bool;
}

typedef MemoryState = {
	var ?availableBytes:Float;
	var ?totalBytes:Float;
	var ?thresholdBytes:Float;
	var ?systemLow:Bool;
	var ?lowRamDevice:Bool;
	var ?memoryClass:Int;
	var ?largeMemoryClass:Int;
	var ?importance:Int;
	var ?trimLevel:Int;
	var ?javaUsedBytes:Float;
	var ?javaMaxBytes:Float;
	var ?nativeHeapBytes:Float;
}

class MemoryPressure
{
	static inline final CLASS:String = "androidmanager/MemoryPressure";

	public static var onTrim(default, null):Event<TrimLevel->Void> = new Event<TrimLevel->Void>();
	public static var onLowMemory(default, null):Event<Void->Void> = new Event<Void->Void>();
	public static var level(default, null):TrimLevel = NONE;

	public static function start():Bool
	{
		#if android
		return JNICache.call(CLASS, "start", "()Z", [], false);
		#else
		return false;
		#end
	}

	public static function stop():Void
	{
		#if android
		JNICache.call(CLASS, "stop", "()V", []);
		#end
	}

	public static function poll():MemoryPressureEvent
	{
		var result:MemoryPressureEvent = {level: 0, highest: 0, events: 0, lastEventMillis: 0, lowMemory: false, running: false};
		#if android
		final text:Null<String> = JNICache.call(CLASS, "poll", "()Ljava/lang/String;", [], null);
		if (text != null)
		{
			try
			{
				result = Json.parse(text);
			}
			catch (_:Dynamic) {}
		}
		#end
		level = result.level;
		if (result.events > 0)
			onTrim.dispatch(result.highest);
		if (result.lowMemory)
			onLowMemory.dispatch();
		return result;
	}

	public static function state():MemoryState
	{
		#if android
		final text:Null<String> = JNICache.call(CLASS, "state", "()Ljava/lang/String;", [], null);
		if (text != null)
		{
			try
			{
				return Json.parse(text);
			}
			catch (_:Dynamic) {}
		}
		#end
		return {};
	}

	public static function shouldFreeCaches():Bool
	{
		return (level : TrimLevel).severity >= 2;
	}
}
