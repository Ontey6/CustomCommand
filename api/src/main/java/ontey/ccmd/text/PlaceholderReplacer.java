package ontey.ccmd.text;

import lombok.NonNull;
import lombok.experimental.Accessors;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.Nullable;

import java.util.*;

@Accessors(fluent = true)
public record PlaceholderReplacer(@NonNull Map<@NonNull Character, @NonNull List<Placeholder>> placeholders) {
	
	public PlaceholderReplacer {
		placeholders = Map.copyOf(placeholders);
	}
	
	public PlaceholderReplacer(@NonNull List<@NonNull Placeholder> placeholders) {
		Map<Character, List<Placeholder>> map = new HashMap<>();
		
		for(var placeholder : placeholders) {
			map.compute(placeholder.format().prefix(), (_, placeholders1) -> {
				if(placeholders1 == null) {
					return new ArrayList<>(List.of(placeholder));
				} else {
					placeholders1.add(placeholder);
					return placeholders1;
				}
			});
		}
		
		this(map);
	}
	
	public String format(@NonNull String input) throws ParseException {
		try {
			// The result is usually shorter or the same length as the original input
			var sb = new StringBuilder(input.length());
			
			for(int i = 0; i < input.length(); i++) {
				char c = input.charAt(i);
				
				var availablePlaceholders = placeholders.get(c);
				
				if(availablePlaceholders == null) { // -> not a prefix char
					sb.append(c);
					continue;
				}
				
				var argumentSb = new StringBuilder();
				PlaceholderFindResult result;
				
					// i + 1 as we are at the prefix character, the name starts one after that
					result = findPlaceholder(input, i + 1, availablePlaceholders, argumentSb);
				
				if(result == null) {
					sb.append(c);
					continue;
				}
				
				i = result.iAfter;
				var placeholder = result.placeholder;
				List<String> arguments = new ArrayList<>();
				
					i = parseArguments(input, placeholder, i, arguments, argumentSb);
				
				String resolved;
					resolved = placeholder.resolve(arguments);
				sb.append(resolved);
			}
			
			return sb.toString();
		} catch(ArgumentException e) {
			throw new ParseException(e.getMessage(), e);
		} catch(IndexOutOfBoundsException e) {
			throw new ParseException("A placeholder is malformed; ends abruptly");
		}
	}
	
	/// @return iAfter
	
	@Contract(mutates = "param4")
	public int parseArguments(@NonNull String input, Placeholder placeholder, int i, List<String> arguments, StringBuilder argumentSb) {
		ArgumentParseResult cur;
		
		while(true) {
			cur = parseArgument(input, placeholder, i, argumentSb);
			
			if(cur == null)
				break;
			
			i = cur.iAfter;
			arguments.add(cur.value);
		}
		return i;
	}
	
	// 'i' is the index of the next splitter/suffix
	private ArgumentParseResult parseArgument(String input, Placeholder placeholder, int i, StringBuilder argumentSb) {
		{
			if(input.length() <= i)
				throw new ParseException("");
			
			char c = input.charAt(i++);
			
			if(c == placeholder.format().suffix())
				return null;
			else if(c != placeholder.format().splitter()) {
				argumentSb.append(c);
				throw new ParseException("");
			}
		}
		
		boolean escaped = false;
		Character quote = null;
		var sb = new StringBuilder();
		
		{
			if(input.length() <= i)
				throw new ParseException("");
			
			char c = input.charAt(i);
			
			for(char quote1 : placeholder.format().quotes()) {
				if(c == quote1) {
					quote = quote1;
					i++;
					break;
				}
			}
		}
		
		for(; i < input.length(); i++) {
			char c = input.charAt(i);
			
			if(escaped) {
				escaped = false;
				sb.append(c);
				continue;
			}
			
			if(c == '\\') {
				escaped = true;
				continue;
			}
			
			if(quote != null && c == quote) {
				i++;
				break;
			}
			
			if(c == placeholder.format().splitter() || c == placeholder.format().suffix()) {
				if(quote == null)
					break;
				
				sb.append(c);
				continue;
			}
			
			sb.append(c);
		}
		
		return new ArgumentParseResult(sb.toString(), i);
	}
	
	@Nullable
	// 'iAfter' is the index after the prefix (where the name starts)
	private PlaceholderFindResult findPlaceholder(String input, int i, List<Placeholder> availablePlaceholders, StringBuilder argumentSb) {
		for(var placeholder : availablePlaceholders) {
			var nextCharsLength = nextCharsLength(input, i, placeholder.name());
			
			if(nextCharsLength == -1) {
				continue;
			}
			
			int nextI = i + nextCharsLength;
			
			if(input.length() <= i) {
				throw new ParseException("");
			}
			
			char charAfterName = input.charAt(nextI);
			
			if(charAfterName == placeholder.format().splitter() || charAfterName == placeholder.format().suffix())
				return new PlaceholderFindResult(placeholder, nextI);
			
		}
		
		return null;
	}
	
	/// @param iAfter The index of the first character after the name
	
	private record PlaceholderFindResult(Placeholder placeholder, int iAfter) {
	
	}
	
	/// @param iAfter The index of the first character after the value, which is either a splitter or suffix
	
	private record ArgumentParseResult(String value, int iAfter) {
	
	}
	
	// 'i' is the index after the prefix (where the name starts)
	private int nextCharsLength(String input, int i, String name) {
		int j = 0;
		while(i < input.length() && j < name.length()) {
			if(input.charAt(i) != name.charAt(j))
				break;
			
			i++;
			j++;
		}
		
		return j == name.length() ? j : -1;
	}
	
	@Override
	public boolean equals(Object obj) {
		if(obj == this) return true;
		if(obj == null || obj.getClass() != this.getClass()) return false;
		var that = (PlaceholderReplacer) obj;
		return Objects.equals(this.placeholders, that.placeholders);
	}
	
	@Override
	public @NonNull String toString() {
		return "PlaceholderReplacer[" +
		  "placeholders=" + placeholders + ']';
	}
}
