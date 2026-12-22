package ontey.ccmd.command.registry;

import com.mojang.brigadier.arguments.*;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.mojang.brigadier.tree.ArgumentCommandNode;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;
import com.mojang.brigadier.tree.RootCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.PaperBrigadier;
import io.papermc.paper.command.brigadier.ShadowBrigNode;
import io.papermc.paper.command.brigadier.argument.CustomArgumentType;
import io.papermc.paper.command.brigadier.argument.VanillaArgumentProviderImpl;
import io.papermc.paper.command.brigadier.argument.WrappedArgumentCommandNode;
import net.minecraft.commands.synchronization.ArgumentTypeInfos;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Set;

import static ontey.ccmd.shared.SharedConstants.pluginMeta;

class Util {
	// Code from paper internals
	
	
	/**
	 * This logic is responsible for unwrapping an API node to be supported by NMS.
	 * See the method implementation for detailed steps.
	 *
	 * @param maybeWrappedNode api provided node / node to be "wrapped"
	 * @return wrapped node
	 */
	@SuppressWarnings({"rawtypes", "unchecked"})
	public static @NotNull CommandNode<CommandSourceStack> unwrapNode(final CommandNode<CommandSourceStack> maybeWrappedNode) {
        /*
        If the type is a shadow node we can assume that the type that it represents is an already supported NMS node.
        This is because these are typically minecraft command nodes.
         */
		if (maybeWrappedNode instanceof final ShadowBrigNode shadowBrigNode) {
			return (CommandNode) shadowBrigNode.getHandle();
		}

        /*
        This node already has had an unwrapped node created, so we can assume that it's safe to reuse that cached copy.
         */
		if (maybeWrappedNode.unwrappedCached != null) {
			return maybeWrappedNode.unwrappedCached;
		}
		
		// convert the pure brig node into one compatible with the nms dispatcher
		return convertFromPureBrigNode(maybeWrappedNode);
	}
	
	private static @NotNull CommandNode<CommandSourceStack> convertFromPureBrigNode(final CommandNode<CommandSourceStack> pureNode) {
        /*
        Logic for converting a node.
         */
		final CommandNode<CommandSourceStack> converted;
		if (pureNode instanceof final LiteralCommandNode<CommandSourceStack> node) {
            /*
            Remap the literal node, we only have to account
            for the redirect in this case.
             */
			converted = simpleUnwrap(node);
		} else if (pureNode instanceof final ArgumentCommandNode<CommandSourceStack, ?> pureArgumentNode) {
			final ArgumentType<?> pureArgumentType = pureArgumentNode.getType();
            /*
            Check to see if this argument type is a wrapped type, if so we know that
            we can unwrap the node to get an NMS type.
             */
			if (pureArgumentType instanceof final CustomArgumentType<?, ?> customArgumentType) {
				final SuggestionProvider<?> suggestionProvider;
				try {
					final Method listSuggestions = customArgumentType.getClass().getMethod("listSuggestions", CommandContext.class, SuggestionsBuilder.class);
					if (listSuggestions.getDeclaringClass() != CustomArgumentType.class) {
						suggestionProvider = customArgumentType::listSuggestions;
					} else {
						suggestionProvider = null;
					}
				} catch (final NoSuchMethodException ex) {
					throw new IllegalStateException("Could not determine if the custom argument type " + customArgumentType + " overrides listSuggestions", ex);
				}
				
				converted = unwrapArgumentWrapper(pureArgumentNode, customArgumentType, customArgumentType.getNativeType(), suggestionProvider);
			} else if (pureArgumentType instanceof final VanillaArgumentProviderImpl.NativeWrapperArgumentType<?, ?> nativeWrapperArgumentType) {
				converted = unwrapArgumentWrapper(pureArgumentNode, nativeWrapperArgumentType, nativeWrapperArgumentType, null); // "null" for suggestion provider so it uses the argument type's suggestion provider

            /*
            If it's not a wrapped type, it either has to be a primitive or an already
            defined NMS type.
            This method allows us to check if this is recognized by vanilla.
             */
			} else if (ArgumentTypeInfos.isClassRecognized(pureArgumentType.getClass())) {
				// Allow any type of argument, as long as it's recognized by the client (but in most cases, this should be API only types)
				// Previously we only allowed whitelisted types.
				converted = simpleUnwrap(pureArgumentNode);
			} else {
				// Unknown argument type was passed
				throw new IllegalArgumentException("Custom unknown argument type was passed, should be wrapped inside an CustomArgumentType.");
			}
			//} else if (pureNode == this) {
			//	return (CommandNode) this.getDispatcher().getRoot();
		} else {
			throw new IllegalArgumentException("Unknown command node passed. Don't know how to unwrap this.");
		}
		
		// Store unwrapped node before unwrapping children to avoid infinite recursion in cyclic redirects.
		converted.wrappedCached = pureNode;
		pureNode.unwrappedCached = converted;

        /*
        Add the children to the node, unwrapping each child in the process.
         */
		for (final CommandNode<CommandSourceStack> child : pureNode.getChildren()) {
			converted.addChild(unwrapNode(child));
		}
		
		return converted;
	}
	
	@SuppressWarnings({"rawtypes", "unchecked"})
	private static CommandNode<CommandSourceStack> unwrapArgumentWrapper(final ArgumentCommandNode pureNode, final ArgumentType pureArgumentType, final ArgumentType possiblyWrappedNativeArgumentType, @Nullable SuggestionProvider argumentTypeSuggestionProvider) {
		validatePrimitiveType(possiblyWrappedNativeArgumentType);
		final CommandNode redirectNode = pureNode.getRedirect() == null ? null : unwrapNode(pureNode.getRedirect());
		// If there is already a custom suggestion provider, ignore the suggestion provider from the argument type
		final SuggestionProvider suggestionProvider = pureNode.getCustomSuggestions() != null ? pureNode.getCustomSuggestions() : argumentTypeSuggestionProvider;
		
		final ArgumentType nativeArgumentType = possiblyWrappedNativeArgumentType instanceof final VanillaArgumentProviderImpl.NativeWrapperArgumentType<?,?> nativeWrapperArgumentType ? nativeWrapperArgumentType.nativeNmsArgumentType() : possiblyWrappedNativeArgumentType;
		return new WrappedArgumentCommandNode<>(pureNode.getName(), pureArgumentType, nativeArgumentType, pureNode.getCommand(), pureNode.getRequirement(), redirectNode, pureNode.getRedirectModifier(), pureNode.isFork(), suggestionProvider);
	}
	
	private static CommandNode<CommandSourceStack> simpleUnwrap(final CommandNode<CommandSourceStack> node) {
		return node.createBuilder()
		  .forward(node.getRedirect() == null ? null : unwrapNode(node.getRedirect()), node.getRedirectModifier(), node.isFork())
		  .build();
	}
	
	/**
	 * Represents argument types that are allowed to exist in the api.
	 * These typically represent primitives that don't need to be wrapped
	 * by NMS.
	 */
	private static final Set<Class<? extends ArgumentType<?>>> ARGUMENT_WHITELIST = Set.of(
	  BoolArgumentType.class,
	  DoubleArgumentType.class,
	  FloatArgumentType.class,
	  IntegerArgumentType.class,
	  LongArgumentType.class,
	  StringArgumentType.class
	);
	
	public static void validatePrimitiveType(ArgumentType<?> type) {
		if (ARGUMENT_WHITELIST.contains(type.getClass())) {
			if (!ArgumentTypeInfos.isClassRecognized(type.getClass())) {
				throw new IllegalArgumentException("This whitelisted primitive argument type is not recognized by the server!");
			}
		} else if (!(type instanceof VanillaArgumentProviderImpl.NativeWrapperArgumentType<?,?> nativeWrapperArgumentType) || !ArgumentTypeInfos.isClassRecognized(nativeWrapperArgumentType.nativeNmsArgumentType().getClass())) {
			throw new IllegalArgumentException("Custom argument type was passed, this was not a recognized type to send to the client! You must only pass vanilla arguments or primitive brig args in the wrapper!");
		}
	}
	
	// End code of Paper internals
	
	public static void registerWithNamespaceAndAliases(RootCommandNode<?> rootNode, LiteralCommandNode<CommandSourceStack> command, List<String> aliases) {
		registerWithNamespace(rootNode, command);
		
		for(var alias : aliases) {
			var aliasCommand = PaperBrigadier.copyLiteral(alias, command);
			registerWithNamespace(rootNode, aliasCommand);
			//rootNode.addChild((LiteralCommandNode) unwrapNode(PaperBrigadier.copyLiteral(alias, command)));
			//rootNode.addChild((LiteralCommandNode) unwrapNode(PaperBrigadier.copyLiteral(pluginMeta.namespace() + ":" + alias, command)));
		}
	}
	
	@SuppressWarnings({"rawtypes", "unchecked"})
	public static void registerWithNamespace(RootCommandNode<?> rootNode, LiteralCommandNode<CommandSourceStack> command) {
		rootNode.addChild((LiteralCommandNode) unwrapNode(command));
		rootNode.addChild((LiteralCommandNode) unwrapNode(PaperBrigadier.copyLiteral(pluginMeta.namespace() + ":" + command.getName(), command)));
	}
}
