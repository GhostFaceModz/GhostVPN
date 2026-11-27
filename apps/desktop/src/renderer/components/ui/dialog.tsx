import * as React from "react";
import * as DialogPrimitive from "@radix-ui/react-dialog";

export function ErrorDialog({
  message,
  onClose,
}: {
  message: string | null;
  onClose: () => void;
}): React.ReactElement {
  return (
    <DialogPrimitive.Root open={Boolean(message)} onOpenChange={(open) => !open && onClose()}>
      <DialogPrimitive.Portal>
        <DialogPrimitive.Overlay className="dialog-overlay" />
        <DialogPrimitive.Content className="dialog">
          <DialogPrimitive.Title asChild>
            <h2>Something got in the way</h2>
          </DialogPrimitive.Title>
          <DialogPrimitive.Description asChild>
            <p>{message}</p>
          </DialogPrimitive.Description>
          <button className="btn primary" type="button" onClick={onClose}>
            OK
          </button>
        </DialogPrimitive.Content>
      </DialogPrimitive.Portal>
    </DialogPrimitive.Root>
  );
}
