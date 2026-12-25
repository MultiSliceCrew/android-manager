package androidmanager.os;

#if android
import androidmanager.jni.JNICache;
#end

enum abstract LogLevel(String) from String to String
{
	var VERBOSE = "V";
	var DEBUG = "D";
	var INFO = "I";
	var WARN = "W";
	var ERROR = "E";
	var FATAL = "F";
	var SILENT = "S";

	public function priority():Int
	{
		return switch (this)
		{
			case "V": 2;
			case "D": 3;
			case "I": 4;
			case "W": 5;
			case "E": 6;
			case "S": 8;
			default: 7;
		}
	}
}

class Logcat
{
	static inline final CLASS:String = "androidmanager/Logcat";

	public static function read(lines:Int = 500, ?level:LogLevel, ?contains:String, ownProcessOnly:Bool = true):String
	{
		#if android
		return JNICache.call(CLASS, "read", "(ILjava/lang/String;Ljava/lang/String;Z)Ljava/lang/String;", [lines, level == null ? "" : (level : String), contains == null ? "" : contains, ownProcessOnly], "");
		#else
		return "";
		#end
	}

	public static function readLines(lines:Int = 500, ?level:LogLevel, ?contains:String, ownProcessOnly:Bool = true):Array<String>
	{
		final text = read(lines, level, contains, ownProcessOnly);
		return text.length == 0 ? [] : [for (line in text.split("\n")) if (line.length > 0) line];
	}

	public static function save(path:String, lines:Int = 2000, ?level:LogLevel, ownProcessOnly:Bool = true):Bool
	{
		#if android
		return JNICache.call(CLASS, "save", "(Ljava/lang/String;ILjava/lang/String;Z)Z", [path, lines, level == null ? "" : (level : String), ownProcessOnly], false);
		#else
		return false;
		#end
	}

	public static function clear():Bool
	{
		#if android
		return JNICache.call(CLASS, "clear", "()Z", [], false);
		#else
		return false;
		#end
	}

	public static function write(message:String, level:LogLevel = INFO, ?tag:String):Void
	{
		#if android
		JNICache.call(CLASS, "write", "(ILjava/lang/String;Ljava/lang/String;)V", [level.priority(), tag == null ? "" : tag, message]);
		#end
	}
}
