package com.kaiserdev.geminitrigger;

import android.os.Binder;
import android.os.IBinder;
import android.os.IInterface;
import android.os.Parcel;
import android.os.ParcelFileDescriptor;
import android.os.RemoteException;
import rikka.shizuku.ShizukuApiConstants;

/**
 * Hand-written Binder IPC interface (AIDL Stub + Proxy) for Shizuku UserService.
 * Avoids requiring separate aidl.exe step in javac pipeline while giving full
 * UID 2000 shell access over official Shizuku.bindUserService().
 */
public interface IShizukuShellBridge extends IInterface {

    String DESCRIPTOR = "com.kaiserdev.geminitrigger.IShizukuShellBridge";

    ShizukuHelper.ExecResult execShell(String command) throws RemoteException;

    String installApk(ParcelFileDescriptor file) throws RemoteException;
    String installSet(ParcelFileDescriptor[] files) throws RemoteException;

    int getMultiAudioFocus() throws RemoteException;
    int setMultiAudioFocus(boolean enabled) throws RemoteException;

    void destroy() throws RemoteException;

    abstract class Stub extends Binder implements IShizukuShellBridge {
        static final int TRANSACTION_execShell = FIRST_CALL_TRANSACTION;
        static final int TRANSACTION_installApk = FIRST_CALL_TRANSACTION + 1;
        static final int TRANSACTION_installSet = FIRST_CALL_TRANSACTION + 2;
        static final int TRANSACTION_getMultiAudioFocus = FIRST_CALL_TRANSACTION + 3;
        static final int TRANSACTION_setMultiAudioFocus = FIRST_CALL_TRANSACTION + 4;
        static final int TRANSACTION_destroy = ShizukuApiConstants.USER_SERVICE_TRANSACTION_destroy;

        public Stub() {
            attachInterface(this, DESCRIPTOR);
        }

        public static IShizukuShellBridge asInterface(IBinder obj) {
            if (obj == null) {
                return null;
            }
            IInterface iin = obj.queryLocalInterface(DESCRIPTOR);
            if (iin instanceof IShizukuShellBridge) {
                return (IShizukuShellBridge) iin;
            }
            return new Proxy(obj);
        }

        @Override
        public IBinder asBinder() {
            return this;
        }

        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
            if (code == INTERFACE_TRANSACTION) {
                reply.writeString(DESCRIPTOR);
                return true;
            }
            if (code == TRANSACTION_destroy) {
                data.enforceInterface(DESCRIPTOR);
                destroy();
                if (reply != null) {
                    reply.writeNoException();
                }
                return true;
            }
            if (code == TRANSACTION_installSet) {
                data.enforceInterface(DESCRIPTOR);
                String result = installSet(data.createTypedArray(ParcelFileDescriptor.CREATOR));
                reply.writeNoException();
                reply.writeString(result);
                return true;
            }
            if (code == TRANSACTION_installApk) {
                data.enforceInterface(DESCRIPTOR);
                String result = installApk(ParcelFileDescriptor.CREATOR.createFromParcel(data));
                reply.writeNoException();
                reply.writeString(result);
                return true;
            }
            if (code == TRANSACTION_getMultiAudioFocus) {
                data.enforceInterface(DESCRIPTOR);
                int state = getMultiAudioFocus();
                if (reply != null) {
                    reply.writeNoException();
                    reply.writeInt(state);
                }
                return true;
            }
            if (code == TRANSACTION_setMultiAudioFocus) {
                data.enforceInterface(DESCRIPTOR);
                boolean en = data.readInt() != 0;
                int state = setMultiAudioFocus(en);
                if (reply != null) {
                    reply.writeNoException();
                    reply.writeInt(state);
                }
                return true;
            }
            if (code == TRANSACTION_execShell) {
                data.enforceInterface(DESCRIPTOR);
                String cmd = data.readString();
                ShizukuHelper.ExecResult result = execShell(cmd);
                if (reply != null) {
                    reply.writeNoException();
                    if (result != null) {
                        reply.writeInt(1);
                        reply.writeInt(result.exitCode);
                        reply.writeString(result.stdout != null ? result.stdout : "");
                        reply.writeString(result.stderr != null ? result.stderr : "");
                    } else {
                        reply.writeInt(0);
                    }
                }
                return true;
            }
            return super.onTransact(code, data, reply, flags);
        }

        private static final class Proxy implements IShizukuShellBridge {
            private final IBinder remote;

            Proxy(IBinder remote) {
                this.remote = remote;
            }

            @Override
            public IBinder asBinder() {
                return remote;
            }

            @Override
            public ShizukuHelper.ExecResult execShell(String command) throws RemoteException {
                Parcel data = Parcel.obtain();
                Parcel reply = Parcel.obtain();
                try {
                    data.writeInterfaceToken(DESCRIPTOR);
                    data.writeString(command);
                    remote.transact(TRANSACTION_execShell, data, reply, 0);
                    reply.readException();
                    ShizukuHelper.ExecResult res = new ShizukuHelper.ExecResult();
                    if (reply.readInt() != 0) {
                        res.exitCode = reply.readInt();
                        String out = reply.readString();
                        String err = reply.readString();
                        res.stdout = out != null ? out : "";
                        res.stderr = err != null ? err : "";
                    } else {
                        res.exitCode = -1;
                        res.stderr = "Null IPC result";
                    }
                    return res;
                } finally {
                    reply.recycle();
                    data.recycle();
                }
            }

            @Override public String installSet(ParcelFileDescriptor[] files) throws RemoteException {
                Parcel request = Parcel.obtain(), reply = Parcel.obtain();
                try {
                    request.writeInterfaceToken(DESCRIPTOR);
                    request.writeTypedArray(files, 0);
                    if (!remote.transact(TRANSACTION_installSet, request, reply, 0))
                        throw new RemoteException("Требуется перезапуск службы Shizuku");
                    reply.readException();
                    return reply.readString();
                } finally {
                    request.recycle();
                    reply.recycle();
                }
            }

            @Override public String installApk(ParcelFileDescriptor file) throws RemoteException {
                Parcel request = Parcel.obtain(), reply = Parcel.obtain();
                try {
                    request.writeInterfaceToken(DESCRIPTOR);
                    file.writeToParcel(request, 0);
                    if (!remote.transact(TRANSACTION_installApk, request, reply, 0))
                        throw new RemoteException("Требуется перезапуск службы Shizuku");
                    reply.readException();
                    return reply.readString();
                } finally {
                    request.recycle();
                    reply.recycle();
                }
            }

            @Override public int getMultiAudioFocus() throws RemoteException {
                Parcel request = Parcel.obtain(), reply = Parcel.obtain();
                try {
                    request.writeInterfaceToken(DESCRIPTOR);
                    if (!remote.transact(TRANSACTION_getMultiAudioFocus, request, reply, 0))
                        throw new RemoteException("Требуется перезапуск службы Shizuku");
                    reply.readException();
                    return reply.readInt();
                } finally {
                    request.recycle();
                    reply.recycle();
                }
            }

            @Override public int setMultiAudioFocus(boolean enabled) throws RemoteException {
                Parcel request = Parcel.obtain(), reply = Parcel.obtain();
                try {
                    request.writeInterfaceToken(DESCRIPTOR);
                    request.writeInt(enabled ? 1 : 0);
                    if (!remote.transact(TRANSACTION_setMultiAudioFocus, request, reply, 0))
                        throw new RemoteException("Требуется перезапуск службы Shizuku");
                    reply.readException();
                    return reply.readInt();
                } finally {
                    request.recycle();
                    reply.recycle();
                }
            }

            @Override
            public void destroy() throws RemoteException {
                Parcel data = Parcel.obtain();
                Parcel reply = Parcel.obtain();
                try {
                    data.writeInterfaceToken(DESCRIPTOR);
                    remote.transact(TRANSACTION_destroy, data, reply, 0);
                    reply.readException();
                } finally {
                    reply.recycle();
                    data.recycle();
                }
            }
        }
    }
}
