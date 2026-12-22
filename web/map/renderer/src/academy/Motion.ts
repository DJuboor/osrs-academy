// academy: an entity's motion and animation as the 530 client runs them, one client cycle (20 ms) at a time: a port of
// rt4 PathingEntity's state with NpcList.processMovement, processFacing and processAnimations, Player.animate (and
// Protocol.animateNpc, the same rule), the spot animation update (Protocol, player mask 0x100), and PathingEntity.move
// and teleport. A replay's tick hands each entity what the server sent that tick (its tile, whom it faces, the
// animation and spot animation it started); the cycles between ticks then walk, turn and animate it as the client does.
// Left out: forced movement, slot animations and sounds. The draw tweens each frame toward the next (Players).
import { BasType } from "../rs/config/bastype/BasType";
import { SeqType } from "../rs/config/seqtype/SeqType";

/** The cache's types the client reads while it runs an entity. */
export type MotionTypes = {
    seq(id: number): SeqType | undefined;
    /** A spot animation's sequence (rt4 SpotAnimType.seqId), -1 for none. */
    spotSeq(id: number): number;
};

// rt4 SeqType's fields, read from the viewer's SeqType (its names for the same opcodes: 2 frameStep is replayoff, 3
// masks the framegroup, 5 forcedPriority the priority, 8 maxLoops the replaycount, 9 precedenceAnimating the looptype,
// 10 priority the movetype, 11 replyMode the exactmove)
const frames = (s: SeqType) => s.frameIds?.length ?? 0;
const delay = (s: SeqType, f: number) => s.frameLengths[f] ?? 0;
const replayoff = (s: SeqType) => s.frameStep;
const replaycount = (s: SeqType) => s.maxLoops;
const priority = (s: SeqType) => s.forcedPriority;
// SeqType.postDecode: unset, 0 without a framegroup and 2 with one
const looptype = (s: SeqType) =>
    s.precedenceAnimating !== -1 ? s.precedenceAnimating : s.masks ? 2 : 0;
const movetype = (s: SeqType) => (s.priority !== -1 ? s.priority : s.masks ? 2 : 0);
const exactmove = (s: SeqType) => s.replyMode;

/** One entity's state (rt4 PathingEntity's fields of the same names). */
export class Mover {
    xFine = 0;
    yFine = 0;
    level = 0;
    // the movement queue: [0] the newest tile, [size - 1] the next one walked to; speed 0 slow, 1 walk, 2 run
    readonly queueX: number[] = new Array(10).fill(0);
    readonly queueY: number[] = new Array(10).fill(0);
    readonly queueSpeed: number[] = new Array(10).fill(0);
    queueSize = 0;
    catchupTicks = 0;
    movementSpeed = 0;
    currentAngle = 0;
    targetAngle = 0;
    standingTurnCounter = 0;
    yawVelocity = 0;
    preciseYaw = 0;
    preciseTargetYaw = 0;
    yawDistanceTraveled = 0;
    yawDecelThreshold = 0;
    yawAccelerating = false;
    faceEntity?: Mover;
    /** PathingEntity.faceX and faceY: a tile it turns to once it stands (fine units of the tile's centre), 0 for none. */
    faceX = 0;
    faceY = 0;
    movementSeqId = -1;
    movementSeqFrame = 0;
    movementSeqDelayClock = 0;
    seqId = -1;
    seqFrame = 0;
    seqDelayClock = 0;
    seqDelay = 0;
    seqReplayCount = 0;
    seqMovementSteps = 0;
    spotAnimId = -1;
    spotAnimStart = 0;
    spotAnimFrame = 0;
    spotAnimDelayClock = 0;
    spotAnimY = 0;
    /** academy: down at 0 hitpoints: an animation that ends holds its last frame (a death lies where it fell). */
    down = false;
    held = false;

    constructor(
        readonly types: MotionTypes,
        /** Its render set (PathingEntity.getBasType): a player's, or an NPC type's; a player's changes with its look
         *  (Player.decodeAppearance: the weapon's own stand and walk, a stone of power's). */
        public bas: BasType,
        readonly size: number,
        /** PathingEntity.turnSpeed: 32 for a player, an NPC's type's rotationspeed. */
        readonly turnSpeed: number,
        /** An NPC type's rotationflag (NpcList.processMovement's rotateOnMove); true for a player. */
        readonly rotateOnMove: boolean,
        /** The world's tick: the academy client walks a tile in one tick of it (NpcList.processMovement). */
        readonly tickMs = 600,
    ) {}
    private movementSubstep = 0;

    /** Where it stands, in tiles (its south-west tile's corner, as the map places it). */
    get x(): number {
        return (this.xFine - this.size * 64) / 128;
    }

    get z(): number {
        return (this.yFine - this.size * 64) / 128;
    }

    /** PathingEntity.teleport: straight to a tile, the queue emptied; [near] (within 8 tiles) queues it as a walk step. */
    teleport(tileX: number, tileY: number, near: boolean): void {
        const s = this.seqId !== -1 ? this.types.seq(this.seqId) : undefined;
        if (s && movetype(s) === 1) this.seqId = -1;
        if (near) {
            const dx = tileX - this.queueX[0],
                dy = tileY - this.queueY[0];
            if (dx >= -8 && dx <= 8 && dy >= -8 && dy <= 8) {
                this.push(tileX, tileY, 1);
                return;
            }
        }
        this.catchupTicks = 0;
        this.queueX[0] = tileX;
        this.queueY[0] = tileY;
        this.queueSize = 0;
        this.seqMovementSteps = 0;
        this.xFine = this.size * 64 + tileX * 128;
        this.yFine = this.size * 64 + tileY * 128;
    }

    /** Protocol's face coordinate: the tile's centre, turned to once it stands. */
    faceTile(tileX: number, tileY: number): void {
        this.faceX = tileX * 128 + 64;
        this.faceY = tileY * 128 + 64;
    }

    /** PathingEntity.move: one step onto the queue, at a speed (1 walk, 2 run). */
    move(tileX: number, tileY: number, speed: number): void {
        const s = this.seqId !== -1 ? this.types.seq(this.seqId) : undefined;
        if (s && movetype(s) === 1) this.seqId = -1;
        this.push(tileX, tileY, speed);
    }

    private push(tileX: number, tileY: number, speed: number): void {
        if (this.queueSize < 9) this.queueSize++;
        for (let i = this.queueSize; i > 0; i--) {
            this.queueX[i] = this.queueX[i - 1];
            this.queueY[i] = this.queueY[i - 1];
            this.queueSpeed[i] = this.queueSpeed[i - 1];
        }
        this.queueX[0] = tileX;
        this.queueY[0] = tileY;
        this.queueSpeed[0] = speed;
    }

    /** Player.animate (Protocol.animateNpc is the same): a sequence starts unless one of higher priority plays; the
     *  one already playing restarts or keeps on by its exactmove. */
    animate(seqId: number, seqDelay: number): void {
        const next = seqId !== -1 ? this.types.seq(seqId) : undefined;
        if (seqId !== -1 && !next) return;
        if (seqId === this.seqId && seqId !== -1) {
            const em = exactmove(next!);
            if (em === 1) {
                this.seqDelay = seqDelay;
                this.seqDelayClock = 0;
                this.seqFrame = 0;
                this.seqReplayCount = 0;
                this.held = false;
            }
            if (em === 2) this.seqReplayCount = 0;
            return;
        }
        const playing = this.seqId !== -1 ? this.types.seq(this.seqId) : undefined;
        if (seqId === -1 || !playing || priority(next!) >= priority(playing)) {
            this.seqFrame = 0;
            this.seqDelay = seqDelay;
            this.seqMovementSteps = this.queueSize;
            this.seqReplayCount = 0;
            this.seqDelayClock = 0;
            this.seqId = seqId;
            this.held = false;
        }
    }

    /** The spot animation update (Protocol, player mask 0x100 and the NPC's): it replaces one of no higher priority,
     *  starting [delay] cycles on at [height]. */
    spot(id: number, delay: number, height: number, loop: number): void {
        const seqOf = (spot: number) => {
            const s = spot >= 0 ? this.types.spotSeq(spot) : -1; // none showing: nothing to look up
            return s >= 0 ? this.types.seq(s) : undefined;
        };
        const now = seqOf(this.spotAnimId),
            next = id !== -1 ? seqOf(id) : undefined;
        const apply =
            id === -1 || this.spotAnimId === -1 || !now || !next || priority(next) >= priority(now);
        if (!apply) return;
        this.spotAnimStart = delay + loop;
        this.spotAnimDelayClock = 0;
        this.spotAnimFrame = 0;
        this.spotAnimId = id;
        if (this.spotAnimStart > loop) this.spotAnimFrame = -1;
        this.spotAnimY = height;
    }

    /** One client cycle: NpcList.processEntity without forced movement (processMovement, processFacing,
     *  processAnimations). */
    cycle(loop: number): void {
        this.processMovement();
        this.processFacing();
        this.processAnimations(loop);
    }

    /** NpcList.processMovement: the stand, or a step toward the next queued tile with its walk, turn or run sequence;
     *  an action whose sequence does not let it move holds the step back (caught up after, at a run's pace). */
    private processMovement(): void {
        const bas = this.bas;
        this.movementSeqId = bas.idleSeqId;
        if (this.queueSize === 0) {
            this.catchupTicks = 0;
            return;
        }
        // held no further than a run's step behind: a fighter that shoots again before its shot's sequence ends would never
        // leave its tile, while the recording walks on
        if (this.seqId !== -1 && this.seqDelay === 0 && this.queueSize <= 2) {
            const seq = this.types.seq(this.seqId);
            if (seq) {
                if (this.seqMovementSteps > 0 && looptype(seq) === 0) {
                    this.catchupTicks++;
                    return;
                }
                if (this.seqMovementSteps <= 0 && movetype(seq) === 0) {
                    this.catchupTicks++;
                    return;
                }
            }
        }
        const startX = this.xFine,
            startY = this.yFine;
        const destX = this.queueX[this.queueSize - 1] * 128 + this.size * 64;
        const destY = this.queueY[this.queueSize - 1] * 128 + this.size * 64;
        if (
            destX - startX > 256 ||
            destX - startX < -256 ||
            destY - startY > 256 ||
            destY - startY < -256
        ) {
            this.xFine = destX;
            this.yFine = destY;
            return;
        }
        if (destX <= startX) {
            if (startX <= destX) {
                if (destY > startY) this.targetAngle = 1024;
                else if (startY > destY) this.targetAngle = 0;
            } else if (destY > startY) this.targetAngle = 768;
            else if (destY < startY) this.targetAngle = 256;
            else this.targetAngle = 512;
        } else if (destY > startY) this.targetAngle = 1280;
        else if (startY > destY) this.targetAngle = 1792;
        else this.targetAngle = 1536;
        // the walk by the step's direction against the way it faces: ahead, a quarter either side, or backward
        let angleDiff = (this.targetAngle - this.currentAngle) & 0x7ff;
        let walk = bas.walkFullTurnSeqId;
        if (angleDiff > 1024) angleDiff -= 2048;
        if (angleDiff >= -256 && angleDiff <= 256) walk = bas.walkSeqId;
        else if (angleDiff >= 256 && angleDiff < 768) walk = bas.walkCWTurnSeqId;
        else if (angleDiff >= -768 && angleDiff <= -256) walk = bas.walkCCWTurnSeqId;
        if (walk === -1) walk = bas.walkSeqId;
        this.movementSeqId = walk;
        let speed = 4;
        let speedMultiplier = 1;
        if (this.rotateOnMove) {
            if (this.currentAngle !== this.targetAngle && !this.faceEntity && this.turnSpeed !== 0)
                speed = 2;
            if (this.queueSize > 2) speed = 6;
            if (this.queueSize > 3) speed = 8;
            if (this.catchupTicks > 0 && this.queueSize > 1) {
                speed = 8;
                this.catchupTicks--;
            }
        } else {
            if (this.queueSize > 1) speed = 6;
            if (this.queueSize > 2) speed = 8;
            if (this.catchupTicks > 0 && this.queueSize > 1) {
                this.catchupTicks--;
                speed = 8;
            }
        }
        if (this.queueSpeed[this.queueSize - 1] === 2) {
            speed <<= 1;
            speedMultiplier = 2;
        } else if (this.queueSpeed[this.queueSize - 1] === 0) {
            speedMultiplier = 0;
            speed >>= 1;
        }
        if (speed < 8 || bas.runSeqId === -1) {
            if (bas.slowWalkSeqId !== -1 && speedMultiplier === 0) {
                if (
                    bas.walkFullTurnSeqId === this.movementSeqId &&
                    bas.slowWalkFullTurnSeqId !== -1
                )
                    this.movementSeqId = bas.slowWalkFullTurnSeqId;
                else if (
                    bas.walkCCWTurnSeqId === this.movementSeqId &&
                    bas.slowWalkCCWTurnSeqId !== -1
                )
                    this.movementSeqId = bas.slowWalkCCWTurnSeqId;
                else if (
                    bas.walkCWTurnSeqId === this.movementSeqId &&
                    bas.slowWalkCWTurnSeqId !== -1
                )
                    this.movementSeqId = bas.slowWalkCWTurnSeqId;
                else this.movementSeqId = bas.slowWalkSeqId;
            }
        } else if (bas.walkFullTurnSeqId === this.movementSeqId && bas.runFullTurnSeqId !== -1)
            this.movementSeqId = bas.runFullTurnSeqId;
        else if (this.movementSeqId === bas.walkCCWTurnSeqId && bas.runCCWTurnSeqId !== -1)
            this.movementSeqId = bas.runCCWTurnSeqId;
        else if (this.movementSeqId === bas.walkCWTurnSeqId && bas.runCWTurnSeqId !== -1)
            this.movementSeqId = bas.runCWTurnSeqId;
        else this.movementSeqId = bas.runSeqId;
        if (bas.movementAcceleration !== -1) {
            speed <<= 7;
            if (this.queueSize === 1) {
                const distX = Math.abs(destX - this.xFine) << 7;
                const speedSq = this.movementSpeed * this.movementSpeed;
                const distY = Math.abs(destY - this.yFine) << 7;
                const maxDist = distX > distY ? distX : distY;
                const decelDist = bas.movementAcceleration * 2 * maxDist;
                if (decelDist < speedSq) this.movementSpeed = (this.movementSpeed / 2) | 0;
                else if (maxDist < speedSq / 2) {
                    this.movementSpeed = Math.max(0, this.movementSpeed - bas.movementAcceleration);
                } else if (this.movementSpeed < speed) {
                    this.movementSpeed = Math.min(
                        speed,
                        this.movementSpeed + bas.movementAcceleration,
                    );
                }
            } else if (speed > this.movementSpeed) {
                this.movementSpeed = Math.min(speed, this.movementSpeed + bas.movementAcceleration);
            } else if (this.movementSpeed > 0) {
                this.movementSpeed = Math.max(0, this.movementSpeed - bas.movementAcceleration);
            }
            speed = Math.max(1, this.movementSpeed >> 7);
        }
        // academy (as its client): the speeds above cross a tile in 600 ms; a world on another tick crosses it in one tick
        if (this.tickMs !== 600) {
            this.movementSubstep += ((speed * 600 * 256) / this.tickMs) | 0;
            speed = Math.max(1, this.movementSubstep >> 8);
            this.movementSubstep &= 0xff;
        }
        if (startX < destX) this.xFine = Math.min(destX, this.xFine + speed);
        else if (startX > destX) this.xFine = Math.max(destX, this.xFine - speed);
        if (startY < destY) this.yFine = Math.min(destY, this.yFine + speed);
        else if (destY < startY) this.yFine = Math.max(destY, this.yFine - speed);
        if (this.xFine === destX && destY === this.yFine) {
            this.queueSize--;
            if (this.seqMovementSteps > 0) this.seqMovementSteps--;
        }
    }

    /** NpcList.processFacing: toward whom it faces (else the way it walks), turnSpeed a cycle, a standing turn playing
     *  the turn sequences; a render set with a yaw acceleration turns by it instead. */
    private processFacing(): void {
        if (this.turnSpeed === 0) return;
        const bas = this.bas;
        const f = this.faceEntity;
        if (f) {
            const dx = this.xFine - f.xFine,
                dy = this.yFine - f.yFine;
            if (dx !== 0 || dy !== 0) this.targetAngle = (Math.atan2(dx, dy) * 325.949) & 0x7ff;
        }
        // NpcList.processFacing: a tile to face is turned to once the walk is done, then forgotten
        if ((this.faceX !== 0 || this.faceY !== 0) && (this.queueSize === 0 || this.catchupTicks > 0)) {
            const dx = this.xFine - this.faceX,
                dy = this.yFine - this.faceY;
            if (dx !== 0 || dy !== 0) this.targetAngle = (Math.atan2(dx, dy) * 325.949) & 0x7ff;
            this.faceX = this.faceY = 0;
        }
        const idx = (this.targetAngle - this.currentAngle) & 0x7ff;
        if (idx === 0) {
            this.standingTurnCounter = 0;
            this.yawVelocity = 0;
        } else if (bas.yawAcceleration === 0) {
            this.standingTurnCounter++;
            let turning: boolean;
            if (idx > 1024) {
                this.currentAngle -= this.turnSpeed;
                turning = true;
                if (idx < this.turnSpeed || idx > 2048 - this.turnSpeed) {
                    this.currentAngle = this.targetAngle;
                    turning = false;
                }
                if (
                    bas.idleSeqId === this.movementSeqId &&
                    (this.standingTurnCounter > 25 || turning)
                )
                    this.movementSeqId =
                        bas.standingCCWTurnSeqId === -1 ? bas.walkSeqId : bas.standingCCWTurnSeqId;
            } else {
                turning = true;
                this.currentAngle += this.turnSpeed;
                if (this.turnSpeed > idx || idx > 2048 - this.turnSpeed) {
                    turning = false;
                    this.currentAngle = this.targetAngle;
                }
                if (
                    bas.idleSeqId === this.movementSeqId &&
                    (this.standingTurnCounter > 25 || turning)
                )
                    this.movementSeqId =
                        bas.standingCWTurnSeqId === -1 ? bas.walkSeqId : bas.standingCWTurnSeqId;
            }
            this.currentAngle &= 0x7ff;
        } else {
            if (bas.idleSeqId === this.movementSeqId && this.standingTurnCounter > 25)
                this.movementSeqId =
                    bas.standingCWTurnSeqId === -1 ? bas.walkSeqId : bas.standingCWTurnSeqId;
            const target = this.targetAngle << 5;
            const capped = (v: number) => (v > 32767 ? 32767 : v);
            if (target !== this.preciseTargetYaw) {
                this.yawDistanceTraveled = 0;
                this.preciseTargetYaw = target;
                const dy = (target - this.preciseYaw) & 0xffff;
                const dy2 = (this.yawVelocity * this.yawVelocity) / (bas.yawAcceleration * 2);
                if (this.yawVelocity > 0 && dy >= dy2 && dy - dy2 < 32768) {
                    this.yawDecelThreshold = (dy / 2) | 0;
                    this.yawAccelerating = true;
                    const maxDecel = capped(
                        (bas.yawMaxSpeed * bas.yawMaxSpeed) / (bas.yawAcceleration * 2),
                    );
                    if (maxDecel < this.yawDecelThreshold) this.yawDecelThreshold = dy - maxDecel;
                } else if (this.yawVelocity < 0 && dy2 <= 65536 - dy && 65536 - dy - dy2 < 32768) {
                    this.yawDecelThreshold = ((65536 - dy) / 2) | 0;
                    this.yawAccelerating = true;
                    const maxDecel = capped(
                        (bas.yawMaxSpeed * bas.yawMaxSpeed) / (bas.yawAcceleration * 2),
                    );
                    if (maxDecel < this.yawDecelThreshold)
                        this.yawDecelThreshold = 65536 - dy - maxDecel;
                } else this.yawAccelerating = false;
            }
            if (this.yawVelocity === 0) {
                const dy = (this.preciseTargetYaw - this.preciseYaw) & 0xffff;
                if (dy < bas.yawAcceleration) this.preciseYaw = this.preciseTargetYaw;
                else {
                    this.yawDistanceTraveled = 0;
                    const dy2 = capped(
                        (bas.yawMaxSpeed * bas.yawMaxSpeed) / (bas.yawAcceleration * 2),
                    );
                    this.yawAccelerating = true;
                    if (dy >= 32768) {
                        this.yawVelocity = -bas.yawAcceleration;
                        this.yawDecelThreshold = ((65536 - dy) / 2) | 0;
                        if (dy2 < this.yawDecelThreshold) this.yawDecelThreshold = 65536 - dy - dy2;
                    } else {
                        this.yawVelocity = bas.yawAcceleration;
                        this.yawDecelThreshold = (dy / 2) | 0;
                        if (dy2 < this.yawDecelThreshold) this.yawDecelThreshold = dy - dy2;
                    }
                }
            } else if (this.yawVelocity <= 0) {
                if (this.yawDistanceTraveled >= this.yawDecelThreshold)
                    this.yawAccelerating = false;
                if (!this.yawAccelerating)
                    this.yawVelocity = Math.min(0, this.yawVelocity + bas.yawAcceleration);
                else if (-bas.yawMaxSpeed < this.yawVelocity)
                    this.yawVelocity -= bas.yawAcceleration;
            } else {
                if (this.yawDecelThreshold <= this.yawDistanceTraveled)
                    this.yawAccelerating = false;
                if (!this.yawAccelerating)
                    this.yawVelocity = Math.max(0, this.yawVelocity - bas.yawAcceleration);
                else if (this.yawVelocity < bas.yawMaxSpeed)
                    this.yawVelocity += bas.yawAcceleration;
            }
            this.preciseYaw = (this.preciseYaw + this.yawVelocity) & 0xffff;
            this.yawDistanceTraveled += Math.abs(this.yawVelocity);
            this.currentAngle = this.preciseYaw >> 5;
        }
    }

    /** NpcList.processAnimations: the movement sequence loops; the spot animation plays once from its start; the action
     *  sequence waits out its delay (or, a looptype 1 one, the steps queued when it started), then plays its frames,
     *  replaying from replayoff up to replaycount times. */
    private processAnimations(loop: number): void {
        if (this.movementSeqId !== -1) {
            const seq = this.types.seq(this.movementSeqId);
            if (!seq || !frames(seq)) this.movementSeqId = -1;
            else {
                this.movementSeqDelayClock++;
                if (
                    frames(seq) > this.movementSeqFrame &&
                    this.movementSeqDelayClock > delay(seq, this.movementSeqFrame)
                ) {
                    this.movementSeqDelayClock = 1;
                    this.movementSeqFrame++;
                }
                if (this.movementSeqFrame >= frames(seq)) {
                    this.movementSeqFrame = 0;
                    this.movementSeqDelayClock = 0;
                }
            }
        }
        if (this.spotAnimId !== -1 && loop >= this.spotAnimStart) {
            const id = this.types.spotSeq(this.spotAnimId);
            const seq = id !== -1 ? this.types.seq(id) : undefined;
            if (!seq || !frames(seq)) this.spotAnimId = -1;
            else {
                if (this.spotAnimFrame < 0) this.spotAnimFrame = 0;
                this.spotAnimDelayClock++;
                if (
                    this.spotAnimFrame < frames(seq) &&
                    delay(seq, this.spotAnimFrame) < this.spotAnimDelayClock
                ) {
                    this.spotAnimFrame++;
                    this.spotAnimDelayClock = 1;
                }
                if (this.spotAnimFrame >= frames(seq)) this.spotAnimId = -1;
            }
        }
        if (this.seqId !== -1 && this.seqDelay <= 1) {
            const seq = this.types.seq(this.seqId);
            if (seq && looptype(seq) === 1 && this.seqMovementSteps > 0) {
                this.seqDelay = 1;
                return;
            }
        }
        if (this.seqId !== -1 && this.seqDelay === 0 && !this.held) {
            const seq = this.types.seq(this.seqId);
            if (!seq || !frames(seq)) this.seqId = -1;
            else {
                this.seqDelayClock++;
                if (this.seqFrame < frames(seq) && this.seqDelayClock > delay(seq, this.seqFrame)) {
                    this.seqDelayClock = 1;
                    this.seqFrame++;
                }
                if (frames(seq) <= this.seqFrame) {
                    const last = frames(seq) - 1;
                    this.seqFrame -= replayoff(seq);
                    this.seqReplayCount++;
                    const ends =
                        this.seqReplayCount >= replaycount(seq) ||
                        this.seqFrame < 0 ||
                        this.seqFrame >= frames(seq);
                    // academy: one down at 0 hitpoints keeps the last frame of what it did (the client removes it instead)
                    if (ends && this.down) {
                        this.seqFrame = last;
                        this.held = true;
                    } else if (ends) this.seqId = -1;
                }
            }
        }
        if (this.seqDelay > 0) this.seqDelay--;
    }

    /** What the client draws (Player.render, Npc.render): the action sequence once its delay is out, and the movement
     *  sequence unless it only stands while an action plays. */
    /** Each with the frame it tweens toward and its delay clock (seqNextFrame and seqDelayClock, the movement's the
     *  same; a next of -1 tweens to nothing), as processAnimations leaves them for the draw. */
    pose(): {
        seq?: SeqType;
        frame: number;
        next: number;
        clock: number;
        move?: SeqType;
        moveFrame: number;
        moveNext: number;
        moveClock: number;
    } {
        const seq =
            this.seqId !== -1 && this.seqDelay === 0 ? this.types.seq(this.seqId) : undefined;
        const move =
            this.movementSeqId === -1 || (this.movementSeqId === this.bas.idleSeqId && seq)
                ? undefined
                : this.types.seq(this.movementSeqId);
        let next = -1;
        if (seq) {
            next = this.seqFrame + 1;
            if (next >= frames(seq)) {
                next -= replayoff(seq);
                if (replaycount(seq) <= this.seqReplayCount + 1 || next < 0 || next >= frames(seq))
                    next = -1;
            }
        }
        const moveNext = move ? (this.movementSeqFrame + 1) % frames(move) : -1;
        return {
            seq,
            frame: this.seqFrame,
            next: this.held ? -1 : next,
            clock: this.seqDelayClock,
            move,
            moveFrame: this.movementSeqFrame,
            moveNext,
            moveClock: this.movementSeqDelayClock,
        };
    }

    /** The spot animation drawn now, if one plays (its sequence's frame, and its height). */
    spotPose(loop: number): { id: number; seq: number; frame: number; height: number } | undefined {
        if (this.spotAnimId === -1 || loop < this.spotAnimStart || this.spotAnimFrame < 0)
            return undefined;
        const seq = this.types.spotSeq(this.spotAnimId);
        if (seq === -1) return undefined;
        return { id: this.spotAnimId, seq, frame: this.spotAnimFrame, height: this.spotAnimY };
    }
}

/** A projectile as the client flies it (rt4 ProjAnim, set up by Protocol's MAP_PROJANIM): from its source, held until
 *  [firstCycle], then each cycle aimed again at its target where it stands now and moved on, to land at [lastCycle].
 *  Positions are fine units (128 a tile); z is a height, negative up, as the client's. */
export class Projectile {
    x = 0;
    y = 0;
    z = 0;
    private velocityX = 0;
    private velocityY = 0;
    private velocityZ = 0;
    private velocity = 0;
    private accelerationZ = 0;
    private isMobile = false;
    yaw = 0;
    pitch = 0;
    seqFrame = 0;
    private frameCycle = 0;

    constructor(
        private readonly types: MotionTypes,
        readonly spotanimId: number,
        private readonly sourceX: number,
        private readonly sourceY: number,
        private readonly sourceZ: number,
        readonly firstCycle: number,
        readonly lastCycle: number,
        private readonly elevationPitch: number,
        private readonly arcScale: number,
        /** The height above its target's ground it lands at. */
        readonly baseZ: number,
    ) {}

    /** ProjAnim.setTarget: aimed at a point from [cycle] (before its first move, it starts [arcScale] out from its
     *  source toward the point); the velocities land it there at lastCycle. */
    setTarget(targetX: number, targetY: number, targetZ: number, cycle: number): void {
        if (!this.isMobile) {
            const dx = targetX - this.sourceX,
                dy = targetY - this.sourceY;
            const dist = Math.sqrt(dx * dx + dy * dy);
            this.z = this.sourceZ;
            this.x = dist ? (this.arcScale * dx) / dist + this.sourceX : this.sourceX;
            this.y = dist ? (this.arcScale * dy) / dist + this.sourceY : this.sourceY;
        }
        const remaining = this.lastCycle + 1 - cycle;
        this.velocityX = (targetX - this.x) / remaining;
        this.velocityY = (targetY - this.y) / remaining;
        this.velocity = Math.sqrt(
            this.velocityX * this.velocityX + this.velocityY * this.velocityY,
        );
        if (this.elevationPitch === -1) {
            this.velocityZ = (targetZ - this.z) / remaining;
        } else {
            if (!this.isMobile)
                this.velocityZ = -this.velocity * Math.tan(this.elevationPitch * 0.02454369);
            this.accelerationZ =
                ((targetZ - this.z - this.velocityZ * remaining) * 2) / (remaining * remaining);
        }
    }

    /** ProjAnim.update: [delta] cycles on, facing the way it flies, its spot animation's frames played (looping from
     *  replayoff). */
    update(delta: number): void {
        this.x += this.velocityX * delta;
        this.y += this.velocityY * delta;
        this.isMobile = true;
        if (this.elevationPitch === -1) {
            this.z += this.velocityZ * delta;
        } else {
            this.z += delta * this.accelerationZ * 0.5 * delta + delta * this.velocityZ;
            this.velocityZ += this.accelerationZ * delta;
        }
        this.yaw =
            (Math.trunc(Math.atan2(this.velocityX, this.velocityY) * 325.949) + 1024) & 0x7ff;
        this.pitch = Math.trunc(Math.atan2(this.velocityZ, this.velocity) * 325.949) & 0x7ff;
        const seqId = this.types.spotSeq(this.spotanimId);
        const seq = seqId !== -1 ? this.types.seq(seqId) : undefined;
        if (!seq || !frames(seq)) return;
        this.frameCycle += delta;
        while (this.frameCycle > delay(seq, this.seqFrame)) {
            this.frameCycle -= delay(seq, this.seqFrame);
            this.seqFrame++;
            if (this.seqFrame >= frames(seq)) {
                this.seqFrame -= replayoff(seq);
                if (this.seqFrame < 0 || this.seqFrame >= frames(seq)) this.seqFrame = 0;
            }
        }
    }
}
