package androidmanager.security;

#if android
import androidmanager.jni.JNICache;
#end

typedef IntegrityReport = {
	var installer:String;
	var fromPlayStore:Bool;
	var sideloaded:Bool;
	var splits:Array<String>;
	var missingSplits:Bool;
	var debuggable:Bool;
	var emulator:Bool;
	var rooted:Bool;
}

class AppIntegrity {
	private static inline final CLASS:String = "androidmanager/AppIntegrity";

	public static var installer(get, never):String;
	public static var splits(get, never):Array<String>;
	public static var missingSplits(get, never):Bool;
	public static var debuggable(get, never):Bool;
	public static var emulator(get, never):Bool;
	public static var rooted(get, never):Bool;

	public static function report():IntegrityReport {
		final fallback:IntegrityReport = {
			installer: "",
			fromPlayStore: false,
			sideloaded: false,
			splits: [],
			missingSplits: false,
			debuggable: false,
			emulator: false,
			rooted: false
		};
		final raw:Null<String> = invoke("getReport", "()Ljava/lang/String;", [], "");
		if (raw == null || raw.length == 0)
			return fallback;
		try {
			final parsed:Dynamic = haxe.Json.parse(raw);
			for (field in Reflect.fields(parsed))
				Reflect.setField(fallback, field, Reflect.field(parsed, field));
		} catch (e:Dynamic) {}
		return fallback;
	}

	private static function get_installer():String
		return invoke("getInstaller", "()Ljava/lang/String;", [], "") ?? "";

	private static function get_splits():Array<String> {
		try {
			final result:Null<Array<String>> = haxe.Json.parse(invoke("getSplits", "()Ljava/lang/String;", [], "[]") ?? "[]");
			return result ?? [];
		} catch (e:Dynamic) {
			return [];
		}
	}

	private static function get_missingSplits():Bool
		return invoke("isMissingSplits", "()Z", [], false);

	private static function get_debuggable():Bool
		return invoke("isDebuggable", "()Z", [], false);

	private static function get_emulator():Bool
		return invoke("isEmulator", "()Z", [], false);

	private static function get_rooted():Bool
		return invoke("isRooted", "()Z", [], false);

	private static function invoke(method:String, signature:String, args:Array<Dynamic>, ?fallback:Dynamic):Dynamic {
		#if android
		return JNICache.call(CLASS, method, signature, args, fallback);
		#else
		return fallback;
		#end
	}
}
