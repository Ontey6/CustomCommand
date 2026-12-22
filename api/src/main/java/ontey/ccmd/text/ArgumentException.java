package ontey.ccmd.text;

/// A checked exception that is thrown when a placeholder requires more or less arguments than specified.
///
/// That simply means that there may not be:
/// - missing arguments
/// - trailing arguments

public class ArgumentException extends Exception {
	
	public ArgumentException(String message) {
		super(message);
	}
}
