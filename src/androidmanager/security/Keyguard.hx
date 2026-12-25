package androidmanager.security;

#if android
import androidmanager.jni.JNICache;
#end
import lime.app.Event;

enum abstract DismissResult(Int) from Int to Int
{
	var PENDING = 0;
	var SUCCEEDED = 1;
	var CANCELLED = 2;
	var ERROR = 3;
}

class Keyguard
{
	static inline final CLASS:String = "androidmanager/Keyguard";

	public static var onDismissResult(default, null):Event<DismissResult->Void> = new Event<DismissResult->Void>();

	public static var keyguardLocked(get, never):Bool;
	public static var keyguardSecure(get, never):Bool;
	public static var deviceLocked(get, never):Bool;
	public static var deviceSecure(get, never):Bool;

	static var waiting:Bool = false;

	public static function requestDismiss():Bool
	{
		#if android
		final started:Bool = JNICache.call(CLASS, "requestDismiss", "()Z", [], false);
		if (started && !waiting)
		{
			waiting = true;
			androidmanager.tools.Poller.add(poll);
		}
		return started;
		#else
		return false;
		#end
	}

	static function poll():Bool
	{
		#if android
		final result:DismissResult = JNICache.call(CLASS, "pollDismissResult", "()I", [], 0);
		if (result == PENDING)
			return false;
		waiting = false;
		onDismissResult.dispatch(result);
		#end
		return true;
	}

	static function bool(method:String):Bool
	{
		#if android
		return JNICache.call(CLASS, method, "()Z", [], false);
		#else
		return false;
		#end
	}

	static inline function get_keyguardLocked():Bool
		return bool("isKeyguardLocked");

	static inline function get_keyguardSecure():Bool
		return bool("isKeyguardSecure");

	static inline function get_deviceLocked():Bool
		return bool("isDeviceLocked");

	static inline function get_deviceSecure():Bool
		return bool("isDeviceSecure");
}
