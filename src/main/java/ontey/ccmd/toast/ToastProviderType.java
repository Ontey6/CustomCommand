package ontey.ccmd.toast;

import fyi.pauli.opentoast.ToastProvider;
import lombok.AllArgsConstructor;

import java.util.function.Supplier;

@AllArgsConstructor
public enum ToastProviderType {
	DEFAULT(ToastProvider::defaultToastProvider),
	ADVANCED(ToastProvider::advancedToastProvider);
	
	private final Supplier<ToastProvider> toastProvider;
	
	public ToastProvider toastProvider() {
		return toastProvider.get();
	}
}
