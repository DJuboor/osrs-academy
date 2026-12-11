# The driven test client's runtime: Java 11, a virtual display, the X and font libraries AWT needs, and Mesa's software
# OpenGL (llvmpipe) so HD runs too (AcademyDriver's `hd on`). The client
# itself (jar, sprites, title, config.json) is mounted at /work/client by `tc up`, so one image serves every build.
FROM eclipse-temurin:11-jre-jammy
RUN apt-get update \
 && apt-get install -y --no-install-recommends xvfb socat libxext6 libxrender1 libxtst6 libxi6 libfreetype6 fontconfig fonts-dejavu-core \
    libgl1 libgl1-mesa-dri libglx-mesa0 \
 && rm -rf /var/lib/apt/lists/*
COPY entrypoint.sh /entrypoint.sh
WORKDIR /work/client
ENTRYPOINT ["/bin/bash", "/entrypoint.sh"]
