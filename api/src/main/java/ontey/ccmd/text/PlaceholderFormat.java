package ontey.ccmd.text;

import lombok.NonNull;

import java.util.List;
import java.util.Objects;

/// A format for a placeholder to be recognized in text
/// @param prefix Indicates the start of the placeholder.
/// @param suffix Indicates the end of the placeholder.
/// @param splitter Indicates the start of the next argument.
/// @param quotes A list of possible quote characters to quote arguments containing the `splitter` or `suffix`

public record PlaceholderFormat(char prefix, char suffix, char splitter, @NonNull List<@NonNull Character> quotes) {
	
	public PlaceholderFormat {
		quotes = List.copyOf(quotes);
		
		for(int i = 0; i < quotes.size(); i++)
			//noinspection ConstantValue
			if(quotes.get(i) == null)
				throw new IllegalArgumentException("'quotes' contains null element at index " + i);
		
		if(Objects.equals(suffix, splitter))
			throw new IllegalArgumentException("Suffix and splitter '" + suffix + "' of PlaceholderFormat are the same");
	}
	
	public static final List<Character> DEFAULT_QUOTES = List.of('"', '\'');
	
	/// The default format for CustomCommand
	///
	/// `<name:arg1>`
	
	@NonNull
	public static final PlaceholderFormat DEFAULT = new PlaceholderFormat('<', '>', ':', DEFAULT_QUOTES),
	
	  /// Commonly used in other plugins
	  ///
	  /// `<name:arg1>`
	  
	  PERCENT = new PlaceholderFormat('%', '%', ':', DEFAULT_QUOTES);
}
