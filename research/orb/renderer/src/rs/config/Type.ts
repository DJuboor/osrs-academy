import { CacheInfo } from "../cache/CacheInfo";
import { CacheType, detectCacheType } from "../cache/CacheType";
import { ByteBuffer } from "../io/ByteBuffer";

export const WIDE_MODEL_OPCODE = 150;

export type ParamsMap = Map<number, number | string | bigint>;

export abstract class Type {
    readonly id: number;

    readonly cacheInfo: CacheInfo;

    readonly cacheType: CacheType;

    static readParamsMap(buf: ByteBuffer, params?: ParamsMap): ParamsMap {
        const count = buf.readUnsignedByte();
        if (!params) {
            params = new Map<number, number | string | bigint>();
        }

        for (let i = 0; i < count; i++) {
            const typeId = buf.readUnsignedByte();
            const key = buf.readMedium();
            switch (typeId) {
                case 0:
                    params.set(key, buf.readInt());
                    break;
                case 1:
                    params.set(key, buf.readString());
                    break;
                case 2:
                    params.set(key, buf.readLong());
                    break;
                default:
                    throw new Error(`Unknown param type ${typeId}`);
            }
        }
        return params;
    }

    constructor(id: number, cacheInfo: CacheInfo) {
        this.id = id;
        this.cacheInfo = cacheInfo;
        this.cacheType = detectCacheType(cacheInfo);
    }

    readString(buffer: ByteBuffer): string {
        const stopValue = this.cacheType !== "dat2" ? 0xa : 0;
        return buffer.readString(stopValue);
    }

    decode(buffer: ByteBuffer): void {
        while (true) {
            if (buffer.offset > buffer.length - 1) {
                throw new Error("Buffer overflow");
            }
            const opcode = buffer.readUnsignedByte();
            if (opcode === 0) {
                break;
            }
            if (this.isWideModelOpcode(opcode)) {
                this.wideModels = true;
                this.decodeOpcode(opcode - WIDE_MODEL_OPCODE, buffer);
                this.wideModels = false;
            } else {
                this.decodeOpcode(opcode, buffer);
            }
        }
    }

    /**
     * Our 530 cache's model ids past 65535 (server/tools/cache/src/Wide.kt): an opcode that names models has a twin at
     * opcode + [WIDE_MODEL_OPCODE], laid out the same with every model id in 4 bytes; [wideModels] is set while it decodes.
     */
    protected wideModels = false;

    /** The type's opcodes that name models, whose wide twins a 530 cache may hold. */
    protected modelOpcodes(): readonly number[] {
        return [];
    }

    private isWideModelOpcode(opcode: number): boolean {
        return (
            this.cacheInfo.game === "runescape" &&
            this.cacheInfo.revision < 582 &&
            opcode > WIDE_MODEL_OPCODE &&
            this.modelOpcodes().includes(opcode - WIDE_MODEL_OPCODE)
        );
    }

    abstract decodeOpcode(opcode: number, buffer: ByteBuffer): void;

    post(): void {}
}
