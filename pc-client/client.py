"""
ScreenCast Pro PC 客户端
用于接收和保存 Android 设备截图
"""

import websocket
import json
import base64
import time
from PIL import Image
from io import BytesIO
import threading

class ScreenCastClient:
    def __init__(self, host='localhost', port=8080):
        self.host = host
        self.port = port
        self.ws = None
        self.screenshot_count = 0
        self.output_dir = './screenshots'
        
    def connect(self):
        """连接到 ScreenCast Pro 服务"""
        url = f"ws://{self.host}:{self.port}"
        print(f"Connecting to {url}...")
        
        self.ws = websocket.WebSocketApp(
            url,
            on_message=self.on_message,
            on_error=self.on_error,
            on_close=self.on_close
        )
        
        self.ws.on_open = self.on_open
        
        # 在新线程中运行 WebSocket
        ws_thread = threading.Thread(target=self.ws.run_forever)
        ws_thread.daemon = True
        ws_thread.start()
        
    def on_open(self, ws):
        """连接成功时调用"""
        print("Connected to ScreenCast Pro")
        print("Commands:")
        print("  'screenshot' - Request screenshot")
        print("  'info' - Get service info")
        print("  'quit' - Disconnect\n")
        
    def on_message(self, ws, message):
        """接收到消息时调用"""
        try:
            data = json.loads(message)
            
            if data.get('type') == 'screenshot':
                self.save_screenshot(data)
            else:
                print(f"Received: {data}")
                
        except json.JSONDecodeError:
            print(f"Received text: {message}")
    
    def on_error(self, ws, error):
        """发生错误时调用"""
        print(f"Error: {error}")
    
    def on_close(self, ws, close_status_code, close_msg):
        """连接关闭时调用"""
        print("Disconnected from ScreenCast Pro")
    
    def save_screenshot(self, data):
        """保存截图"""
        try:
            width = data.get('width', 0)
            height = data.get('height', 0)
            base64_data = data.get('data', '')
            
            if not base64_data:
                print("No image data received")
                return
            
            # 解码 Base64
            image_bytes = base64.b64decode(base64_data)
            
            # 使用 PIL 打开和保存图像
            image = Image.open(BytesIO(image_bytes))
            
            # 创建文件名
            self.screenshot_count += 1
            filename = f"screenshot_{self.screenshot_count:04d}_{width}x{height}.png"
            filepath = f"{self.output_dir}/{filename}"
            
            # 保存图像
            image.save(filepath, 'PNG')
            print(f"Saved: {filepath}")
            
        except Exception as e:
            print(f"Error saving screenshot: {e}")
    
    def request_screenshot(self):
        """请求截图"""
        if self.ws:
            self.ws.send("screenshot")
    
    def get_info(self):
        """获取服务信息"""
        if self.ws:
            self.ws.send("info")
    
    def disconnect(self):
        """断开连接"""
        if self.ws:
            self.ws.close()

def main():
    import os
    
    # 创建输出目录
    client = ScreenCastClient()
    os.makedirs(client.output_dir, exist_ok=True)
    
    print("=" * 50)
    print("ScreenCast Pro PC Client")
    print("=" * 50)
    
    try:
        client.connect()
        
        # 交互式命令行
        while True:
            cmd = input("\nEnter command: ").strip().lower()
            
            if cmd == 'screenshot':
                client.request_screenshot()
            elif cmd == 'info':
                client.get_info()
            elif cmd == 'quit' or cmd == 'exit':
                break
            elif cmd:
                print("Unknown command. Use: screenshot, info, quit")
                
    except KeyboardInterrupt:
        print("\nInterrupted")
    finally:
        client.disconnect()
        print("Disconnected")

if __name__ == '__main__':
    main()
