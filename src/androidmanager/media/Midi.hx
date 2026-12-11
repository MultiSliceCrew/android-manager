package androidmanager.media;

import androidmanager.tools.Poller;
#if android
import androidmanager.jni.JNICache;
#end
import lime.app.Event;

typedef MidiDeviceInfo = {
	var id:Int;
	var name:String;
	var manufacturer:String;
	var product:String;
	var inputs:Int;
	var outputs:Int;
	var type:String;
	var open:Bool;
}

typedef MidiMessage = {
	var type:String;
	var device:Int;
	var channel:Int;
	var data1:Int;
	var data2:Int;
	var time:Float;
}

class Midi {
	private static inline final CLASS:String = "androidmanager/MidiDevices";

	public static var onNoteOn(default, null):Event<(note:Int, velocity:Int, channel:Int) -> Void> = new Event<(Int, Int, Int) -> Void>();
	public static var onNoteOff(default, null):Event<(note:Int, channel:Int) -> Void> = new Event<(Int, Int) -> Void>();
	public static var onControl(default, null):Event<(control:Int, value:Int, channel:Int) -> Void> = new Event<(Int, Int, Int) -> Void>();
	public static var onPitchBend(default, null):Event<(value:Int, channel:Int) -> Void> = new Event<(Int, Int) -> Void>();
	public static var onMessage(default, null):Event<MidiMessage->Void> = new Event<MidiMessage->Void>();
	public static var onDeviceAdded(default, null):Event<MidiDeviceInfo->Void> = new Event<MidiDeviceInfo->Void>();
	public static var onDeviceRemoved(default, null):Event<MidiDeviceInfo->Void> = new Event<MidiDeviceInfo->Void>();
	public static var onDeviceOpened(default, null):Event<MidiDeviceInfo->Void> = new Event<MidiDeviceInfo->Void>();
	public static var onDeviceFailed(default, null):Event<MidiDeviceInfo->Void> = new Event<MidiDeviceInfo->Void>();

	public static var supported(get, never):Bool;
	public static var listening(default, null):Bool = false;
	public static var openCount(get, never):Int;
	public static var autoOpen:Bool = true;

	static var held:Map<Int, Bool> = [];
	static var polling:Bool = false;

	public static function devices():Array<MidiDeviceInfo>
		return parse(invoke("listDevices", "()Ljava/lang/String;", [], "[]"), []);

	public static function start():Bool {
		listening = invoke("startListening", "()Z", [], false);
		if (!listening)
			return false;
		if (autoOpen)
			for (device in devices())
				if (device.outputs > 0)
					open(device.id);
		if (!polling) {
			polling = true;
			Poller.add(function():Bool {
				if (!listening) {
					polling = false;
					return true;
				}
				poll();
				return false;
			});
		}
		return true;
	}

	public static function stop():Void {
		listening = false;
		invoke("stopListening", "()V", []);
		invoke("closeAll", "()V", []);
		held.clear();
	}

	public static function open(id:Int):Bool
		return invoke("open", "(I)Z", [id], false);

	public static function close(id:Int):Void
		invoke("close", "(I)V", [id]);

	public static function isHeld(note:Int, channel:Int = -1):Bool {
		if (channel >= 0)
			return held.exists(channel * 128 + note);
		for (key in held.keys())
			if (key % 128 == note)
				return true;
		return false;
	}

	public static function noteName(note:Int):String {
		final names:Array<String> = ["C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"];
		return names[note % 12] + Std.string(Std.int(note / 12) - 1);
	}

	public static function poll():Void {
		final events:Array<Dynamic> = parse(invoke("pollEvents", "()Ljava/lang/String;", [], ""), []);
		for (event in events) {
			final type:String = event.type;
			switch (type) {
				case "added":
					onDeviceAdded.dispatch(event.device);
					if (autoOpen && listening && event.device.outputs > 0)
						open(event.device.id);
				case "removed":
					onDeviceRemoved.dispatch(event.device);
				case "opened":
					onDeviceOpened.dispatch(event.device);
				case "failed":
					onDeviceFailed.dispatch(event.device);
				default:
					final message:MidiMessage = event;
					onMessage.dispatch(message);
					switch (type) {
						case "noteOn":
							held.set(message.channel * 128 + message.data1, true);
							onNoteOn.dispatch(message.data1, message.data2, message.channel);
						case "noteOff":
							held.remove(message.channel * 128 + message.data1);
							onNoteOff.dispatch(message.data1, message.channel);
						case "control":
							onControl.dispatch(message.data1, message.data2, message.channel);
						case "pitchBend":
							onPitchBend.dispatch(message.data2, message.channel);
					}
			}
		}
	}

	private static function parse<T>(content:Null<String>, fallback:T):T {
		if (content == null || content.length == 0)
			return fallback;
		try {
			final result:Null<T> = haxe.Json.parse(content);
			return result != null ? result : fallback;
		} catch (e:Dynamic) {
			return fallback;
		}
	}

	private static function get_supported():Bool
		return invoke("isSupported", "()Z", [], false);

	private static function get_openCount():Int
		return invoke("openCount", "()I", [], 0);

	private static function invoke(method:String, signature:String, args:Array<Dynamic>, ?fallback:Dynamic):Dynamic {
		#if android
		return JNICache.call(CLASS, method, signature, args, fallback);
		#else
		return fallback;
		#end
	}
}
