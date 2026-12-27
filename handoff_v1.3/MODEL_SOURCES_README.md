# 转换好的 ONNX 模型单独获取/生成说明

完整交接包（83MB）里已经包含以下 4 个转换好的 .onnx 文件，路径 `app/src/main/assets/models/`：
1. real_esrgan_general_x4v3.onnx （原 v1.2.0 内置轻量超分）
2. real_esrgan_x4plus.onnx （x4plus 高清超分，23 RRDB，动态输入，4x）
3. realesrgan_x4plus_anime_6b.onnx （Anime6B 动漫超分，6 RRDB，动态输入，4x）
4. u2netp.onnx （抠图模型，官方直接发布，MD5 8e83ca70e441ab06c318d82300c84806）

如果你只上传了轻量代码包（不含 .onnx），有两种补模型方式：
A. 让对方 AI 在代码环境里自己转换（压缩包 handoff_v1.3/export_sr.py 就是已经实测跑通的导出脚本）：
   - x4plus 原始权重: https://github.com/xinntao/Real-ESRGAN/releases/download/v0.1.0/RealESRGAN_x4plus.pth
   - Anime6B 原始权重（可用镜像）: https://huggingface.co/amd/realesrgan-x4plus-anime-6b/resolve/main/RealESRGAN_x4plus_anime_6B.pth
     （注意 GitHub release tag v0.2.1 / v0.2.1.0 直链是 404 死链，不要重试；Comfy-Org 仓库里也没有这个文件名）
   - u2netp.onnx 直接下载: https://github.com/danielgatis/rembg/releases/download/v0.0.0/u2netp.onnx
   - 许可证（放 assets/models/ 一起打包）：
     - https://raw.githubusercontent.com/xinntao/Real-ESRGAN/master/LICENSE
     - https://huggingface.co/amd/realesrgan-x4plus-anime-6b/raw/main/LICENSE
     - https://raw.githubusercontent.com/xuebinqin/U-2-Net/master/LICENSE
B. 或者跟豆包说“把 assets/models 里的某个 onnx 单独发我”，只下那一个文件传上去（单个最大 64MB 左右，u2netp 只有 4.4MB、anime6b 只有 18MB，都很好传）。
