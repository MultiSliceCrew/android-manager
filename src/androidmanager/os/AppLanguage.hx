package androidmanager.os;

#if android
import androidmanager.jni.JNICache;
#end

class AppLanguage
{
	static inline final CLASS:String = "androidmanager/AppLanguage";

	public static var systemSupported(get, never):Bool;

	public static function get():Array<String>
	{
		#if android
		final tags:String = JNICache.call(CLASS, "get", "()Ljava/lang/String;", [], "");
		return split(tags);
		#else
		return [];
		#end
	}

	public static function set(tags:Array<String>):Bool
	{
		#if android
		return JNICache.call(CLASS, "set", "(Ljava/lang/String;)Z", [tags == null ? "" : tags.join(",")], false);
		#else
		return false;
		#end
	}

	public static function reset():Bool
	{
		return set([]);
	}

	public static function systemLocales():Array<String>
	{
		#if android
		return split(JNICache.call(CLASS, "systemLocales", "()Ljava/lang/String;", [], ""));
		#else
		return [];
		#end
	}

	public static function current():String
	{
		final chosen = get();
		if (chosen.length > 0)
			return chosen[0];
		final system = systemLocales();
		return system.length > 0 ? system[0] : "en";
	}

	static function get_systemSupported():Bool
	{
		#if android
		return JNICache.call(CLASS, "isSystemSupported", "()Z", [], false);
		#else
		return false;
		#end
	}

	static function split(tags:Null<String>):Array<String>
	{
		if (tags == null || tags.length == 0)
			return [];
		return [for (tag in tags.split(",")) if (StringTools.trim(tag).length > 0) StringTools.trim(tag)];
	}
}
