package androidmanager.games;

#if android
import androidmanager.jni.JNICache;
#end

enum abstract GameModeType(Int) from Int to Int
{
	var UNSUPPORTED = 0;
	var STANDARD = 1;
	var PERFORMANCE = 2;
	var BATTERY = 3;
	var CUSTOM = 4;

	public function toString():String
	{
		return switch (this)
		{
			case 1: "standard";
			case 2: "performance";
			case 3: "battery";
			case 4: "custom";
			default: "unsupported";
		}
	}
}

enum abstract GameStateMode(Int) from Int to Int
{
	var UNKNOWN = 0;
	var NONE = 1;
	var GAMEPLAY_INTERRUPTIBLE = 2;
	var GAMEPLAY_UNINTERRUPTIBLE = 3;
	var CONTENT = 4;
}

class GameMode
{
	static inline final CLASS:String = "androidmanager/GameModeManager";

	public static var supported(get, never):Bool;
	public static var stateSupported(get, never):Bool;
	public static var mode(get, never):GameModeType;
	public static var loading(get, never):Bool;

	public static function setState(isLoading:Bool, state:GameStateMode = GAMEPLAY_INTERRUPTIBLE):Bool
	{
		#if android
		return JNICache.call(CLASS, "setGameState", "(ZI)Z", [isLoading, (state : Int)], false);
		#else
		return false;
		#end
	}

	public static inline function startLoading():Bool
		return setState(true, NONE);

	public static inline function finishLoading(state:GameStateMode = GAMEPLAY_INTERRUPTIBLE):Bool
		return setState(false, state);

	public static inline function enterGameplay(uninterruptible:Bool = false):Bool
		return setState(false, uninterruptible ? GAMEPLAY_UNINTERRUPTIBLE : GAMEPLAY_INTERRUPTIBLE);

	public static inline function enterMenus():Bool
		return setState(false, CONTENT);

	public static function prefersPerformance():Bool
		return mode == PERFORMANCE;

	public static function prefersBattery():Bool
		return mode == BATTERY;

	static function get_supported():Bool
	{
		#if android
		return JNICache.call(CLASS, "isSupported", "()Z", [], false);
		#else
		return false;
		#end
	}

	static function get_stateSupported():Bool
	{
		#if android
		return JNICache.call(CLASS, "isStateSupported", "()Z", [], false);
		#else
		return false;
		#end
	}

	static function get_mode():GameModeType
	{
		#if android
		return JNICache.call(CLASS, "getGameMode", "()I", [], 0);
		#else
		return UNSUPPORTED;
		#end
	}

	static function get_loading():Bool
	{
		#if android
		return JNICache.call(CLASS, "isLoading", "()Z", [], false);
		#else
		return false;
		#end
	}
}
