#!/usr/bin/env bash
# Once per Mac: has Xcode's automatic signing register the app's identifier on the Apple developer team of this Mac's
# "Apple Development" certificate and make its development profile (for the phones the team has registered). It builds
# an empty app under that identifier (target/sign) with -allowProvisioningUpdates; the profile lands with Xcode's others.
set -euo pipefail
cd "$(dirname "$0")/.."
id="${1:-$(uv run -q --script ../deploy/config.py get ios_app_id)}" # config.yaml's ios_app_id
team=${IOS_TEAM:-$(security find-certificate -c "Apple Development" -p | openssl x509 -noout -subject | sed -E 's/.*OU *= *([A-Z0-9]{10}).*/\1/')}
[ ${#team} = 10 ] || { echo "no Apple Development certificate in the keychain"; exit 1; }
rm -rf target/sign && mkdir -p target/sign/Stub.xcodeproj
printf '#import <UIKit/UIKit.h>\nint main(int argc, char *argv[]) { return UIApplicationMain(argc, argv, nil, nil); }\n' > target/sign/main.m
cat > target/sign/Stub.xcodeproj/project.pbxproj <<PBX
// !\$*UTF8*\$!
{
	archiveVersion = 1;
	classes = {};
	objectVersion = 56;
	objects = {
		AA0000000000000000000001 = {isa = PBXBuildFile; fileRef = AA0000000000000000000002; };
		AA0000000000000000000002 = {isa = PBXFileReference; lastKnownFileType = sourcecode.c.objc; path = main.m; sourceTree = "<group>"; };
		AA0000000000000000000003 = {isa = PBXFileReference; explicitFileType = wrapper.application; includeInIndex = 0; path = Stub.app; sourceTree = BUILT_PRODUCTS_DIR; };
		AA0000000000000000000004 = {isa = PBXGroup; children = (AA0000000000000000000002, AA0000000000000000000005, ); sourceTree = "<group>"; };
		AA0000000000000000000005 = {isa = PBXGroup; children = (AA0000000000000000000003, ); name = Products; sourceTree = "<group>"; };
		AA0000000000000000000006 = {isa = PBXSourcesBuildPhase; buildActionMask = 2147483647; files = (AA0000000000000000000001, ); runOnlyForDeploymentPostprocessing = 0; };
		AA0000000000000000000007 = {isa = PBXNativeTarget; buildConfigurationList = AA000000000000000000000A; buildPhases = (AA0000000000000000000006, ); buildRules = (); dependencies = (); name = Stub; productName = Stub; productReference = AA0000000000000000000003; productType = "com.apple.product-type.application"; };
		AA0000000000000000000008 = {isa = PBXProject; attributes = {LastUpgradeCheck = 1600; }; buildConfigurationList = AA0000000000000000000009; compatibilityVersion = "Xcode 14.0"; developmentRegion = en; hasScannedForEncodings = 0; knownRegions = (en, Base, ); mainGroup = AA0000000000000000000004; productRefGroup = AA0000000000000000000005; projectDirPath = ""; projectRoot = ""; targets = (AA0000000000000000000007, ); };
		AA0000000000000000000009 = {isa = XCConfigurationList; buildConfigurations = (AA000000000000000000000B, ); defaultConfigurationIsVisible = 0; defaultConfigurationName = Debug; };
		AA000000000000000000000A = {isa = XCConfigurationList; buildConfigurations = (AA000000000000000000000C, ); defaultConfigurationIsVisible = 0; defaultConfigurationName = Debug; };
		AA000000000000000000000B = {isa = XCBuildConfiguration; buildSettings = {SDKROOT = iphoneos; IPHONEOS_DEPLOYMENT_TARGET = 16.0; }; name = Debug; };
		AA000000000000000000000C = {isa = XCBuildConfiguration; buildSettings = {CODE_SIGN_STYLE = Automatic; DEVELOPMENT_TEAM = $team; GENERATE_INFOPLIST_FILE = YES; OTHER_LDFLAGS = "-framework UIKit"; INFOPLIST_KEY_UILaunchScreen_Generation = YES; PRODUCT_BUNDLE_IDENTIFIER = $id; PRODUCT_NAME = "\$(TARGET_NAME)"; TARGETED_DEVICE_FAMILY = "1,2"; }; name = Debug; };
	};
	rootObject = AA0000000000000000000008;
}
PBX
xcodebuild -project target/sign/Stub.xcodeproj -target Stub -configuration Debug -destination 'generic/platform=iOS' \
  -allowProvisioningUpdates -allowProvisioningDeviceRegistration SYMROOT="$PWD/target/sign/build" build
