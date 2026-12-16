import { ByteBuffer } from "../../io/ByteBuffer";
import { Type } from "../Type";

const id = (v: number) => (v === 0xffff ? -1 : v); // academy

export class BasType extends Type {
    idleSeqId = -1;
    walkSeqId = -1;
    runSeqId = -1; // academy: the live map's runners
    // academy: what rt4 BasType keeps for its movement choice (NpcList.processMovement, processFacing), by the client's names
    slowWalkSeqId = -1;
    slowWalkFullTurnSeqId = -1;
    slowWalkCCWTurnSeqId = -1;
    slowWalkCWTurnSeqId = -1;
    runFullTurnSeqId = -1;
    runCCWTurnSeqId = -1;
    runCWTurnSeqId = -1;
    yawAcceleration = 0;
    yawMaxSpeed = 0;
    movementAcceleration = -1;
    standingCCWTurnSeqId = -1;
    standingCWTurnSeqId = -1;
    walkFullTurnSeqId = -1;
    walkCCWTurnSeqId = -1;
    walkCWTurnSeqId = -1;

    modelRotateTranslate?: number[][];

    override decodeOpcode(opcode: number, buffer: ByteBuffer): void {
        if (opcode === 1) {
            this.idleSeqId = buffer.readUnsignedShort();
            this.walkSeqId = buffer.readUnsignedShort();
            if (this.idleSeqId === 0xffff) {
                this.idleSeqId = -1;
            }
            if (this.walkSeqId === 0xffff) {
                this.walkSeqId = -1;
            }
        } else if (opcode === 2) {
            this.slowWalkSeqId = id(buffer.readUnsignedShort());
        } else if (opcode === 3) {
            this.slowWalkFullTurnSeqId = id(buffer.readUnsignedShort());
        } else if (opcode === 4) {
            this.slowWalkCCWTurnSeqId = id(buffer.readUnsignedShort());
        } else if (opcode === 5) {
            this.slowWalkCWTurnSeqId = id(buffer.readUnsignedShort());
        } else if (opcode === 6) {
            this.runSeqId = buffer.readUnsignedShort();
            if (this.runSeqId === 0xffff) {
                this.runSeqId = -1;
            }
        } else if (opcode === 7) {
            this.runFullTurnSeqId = id(buffer.readUnsignedShort());
        } else if (opcode === 8) {
            this.runCCWTurnSeqId = id(buffer.readUnsignedShort());
        } else if (opcode === 9) {
            this.runCWTurnSeqId = id(buffer.readUnsignedShort());
        } else if (opcode === 26) {
            const anInt1059 = buffer.readUnsignedByte() * 4;
            const anInt1050 = buffer.readUnsignedByte() * 4;
        } else if (opcode === 27) {
            if (!this.modelRotateTranslate) {
                this.modelRotateTranslate = new Array(12);
            }
            const bodyPartId = buffer.readUnsignedByte();
            this.modelRotateTranslate[bodyPartId] = new Array(6);
            for (let type = 0; type < 6; type++) {
                /*
                 * 0 -Rotate X
                 * 1 - Rotate Y
                 * 2 - Rotate Z
                 * 3 - Translate X
                 * 4 - Translate Y
                 * 5 - Translate Z
                 */
                this.modelRotateTranslate[bodyPartId][type] = buffer.readShort();
            }
        } else if (opcode === 29) {
            this.yawAcceleration = buffer.readUnsignedByte();
        } else if (opcode === 30) {
            this.yawMaxSpeed = buffer.readUnsignedShort();
        } else if (opcode === 31) {
            const rollAcceleration = buffer.readUnsignedByte();
        } else if (opcode === 32) {
            const rollMaxSpeed = buffer.readUnsignedShort();
        } else if (opcode === 33) {
            const rollTargetAngle = buffer.readShort();
        } else if (opcode === 34) {
            const pitchAcceleration = buffer.readUnsignedByte();
        } else if (opcode === 35) {
            const pitchMaxSpeed = buffer.readUnsignedShort();
        } else if (opcode === 36) {
            const pitchTargetAngle = buffer.readShort();
        } else if (opcode === 37) {
            this.movementAcceleration = buffer.readUnsignedByte();
        } else if (opcode === 38) {
            this.standingCCWTurnSeqId = id(buffer.readUnsignedShort());
        } else if (opcode === 39) {
            this.standingCWTurnSeqId = id(buffer.readUnsignedShort());
        } else if (opcode === 40) {
            this.walkFullTurnSeqId = id(buffer.readUnsignedShort());
        } else if (opcode === 41) {
            this.walkCCWTurnSeqId = id(buffer.readUnsignedShort());
        } else if (opcode === 42) {
            this.walkCWTurnSeqId = id(buffer.readUnsignedShort());
        } else if (opcode === 43) {
            buffer.readUnsignedShort();
        } else if (opcode === 44) {
            buffer.readUnsignedShort();
        } else if (opcode === 45) {
            buffer.readUnsignedShort();
        } else if (opcode === 46) {
            const anInt203 = buffer.readUnsignedShort();
        } else if (opcode === 47) {
            const anInt198 = buffer.readUnsignedShort();
        } else if (opcode === 48) {
            const anInt194 = buffer.readUnsignedShort();
        } else if (opcode === 49) {
            const anInt211 = buffer.readUnsignedShort();
        } else if (opcode === 50) {
            const anInt202 = buffer.readUnsignedShort();
        } else if (opcode === 51) {
            const anInt222 = buffer.readUnsignedShort();
        } else if (opcode === 52) {
            const count = buffer.readUnsignedByte();
            for (let i = 0; i < count; i++) {
                buffer.readUnsignedShort();
                buffer.readUnsignedByte();
            }
        } else if (opcode === 53) {
            const bool = false;
        } else if (opcode === 54) {
            const v0 = buffer.readUnsignedByte() << 6;
            const v1 = buffer.readUnsignedByte() << 6;
        } else if (opcode === 55) {
            const bodyPartId = buffer.readUnsignedByte();
            buffer.readUnsignedShort();
        } else if (opcode === 54) {
            const bodyPartId = buffer.readUnsignedByte();
            for (let i = 0; i < 3; i++) {
                buffer.readShort();
            }
        } else {
            throw new Error("BasType: Unknown opcode: " + opcode);
        }
    }
}
